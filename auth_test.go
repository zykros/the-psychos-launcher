package main

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

// fakeAuth stands in for Microsoft, Xbox Live and Minecraft services and
// checks that each step is handed what the previous one returned.
func fakeAuth(t *testing.T, xstsXErr int64, mcLoginStatus, profileStatus int) (polls *int) {
	t.Helper()
	polls = new(int)
	mux := http.NewServeMux()
	srv := httptest.NewServer(mux)
	t.Cleanup(srv.Close)
	reply := func(w http.ResponseWriter, status int, v any) {
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(status)
		json.NewEncoder(w).Encode(v)
	}
	body := func(r *http.Request) map[string]any {
		var m map[string]any
		b, _ := io.ReadAll(r.Body)
		json.Unmarshal(b, &m)
		return m
	}
	mux.HandleFunc("/device", func(w http.ResponseWriter, r *http.Request) {
		r.ParseForm()
		if r.Form.Get("client_id") != "app-123" || r.Form.Get("scope") != msScope {
			reply(w, 400, map[string]string{"error": "invalid_client"})
			return
		}
		reply(w, 200, map[string]any{"device_code": "DEV", "user_code": "ABCD1234", "verification_uri": "https://www.microsoft.com/link", "interval": 1, "expires_in": 900})
	})
	mux.HandleFunc("/token", func(w http.ResponseWriter, r *http.Request) {
		r.ParseForm()
		switch r.Form.Get("grant_type") {
		case "refresh_token":
			if r.Form.Get("refresh_token") != "REFRESH1" {
				reply(w, 400, map[string]string{"error": "invalid_grant"})
				return
			}
			reply(w, 200, map[string]string{"access_token": "MS2", "refresh_token": "REFRESH2"})
		default:
			*polls++
			if r.Form.Get("device_code") != "DEV" || *polls < 2 {
				reply(w, 400, map[string]string{"error": "authorization_pending"})
				return
			}
			reply(w, 200, map[string]string{"access_token": "MS1", "refresh_token": "REFRESH1"})
		}
	})
	mux.HandleFunc("/xbl", func(w http.ResponseWriter, r *http.Request) {
		ticket, _ := body(r)["Properties"].(map[string]any)["RpsTicket"].(string)
		if !strings.HasPrefix(ticket, "d=MS") {
			reply(w, 400, nil)
			return
		}
		reply(w, 200, map[string]any{"Token": "XBL", "DisplayClaims": map[string]any{"xui": []map[string]string{{"uhs": "HASH"}}}})
	})
	mux.HandleFunc("/xsts", func(w http.ResponseWriter, r *http.Request) {
		if xstsXErr != 0 {
			reply(w, 401, map[string]any{"XErr": xstsXErr})
			return
		}
		tokens, _ := body(r)["Properties"].(map[string]any)["UserTokens"].([]any)
		if len(tokens) != 1 || tokens[0] != "XBL" {
			reply(w, 400, nil)
			return
		}
		reply(w, 200, map[string]any{"Token": "XSTS"})
	})
	mux.HandleFunc("/mc", func(w http.ResponseWriter, r *http.Request) {
		if mcLoginStatus != 200 {
			reply(w, mcLoginStatus, map[string]string{"error": "FORBIDDEN"})
			return
		}
		if body(r)["identityToken"] != "XBL3.0 x=HASH;XSTS" {
			reply(w, 401, nil)
			return
		}
		reply(w, 200, map[string]any{"access_token": "MCTOKEN", "expires_in": 86400})
	})
	mux.HandleFunc("/profile", func(w http.ResponseWriter, r *http.Request) {
		if profileStatus != 200 || r.Header.Get("Authorization") != "Bearer MCTOKEN" {
			reply(w, 404, map[string]string{"error": "NOT_FOUND"})
			return
		}
		reply(w, 200, map[string]string{"id": "0123456789abcdef0123456789abcdef", "name": "Steve"})
	})
	old := []string{msDeviceURL, msTokenURL, xblURL, xstsURL, mcLoginURL, mcProfileURL}
	msDeviceURL, msTokenURL, xblURL, xstsURL, mcLoginURL, mcProfileURL =
		srv.URL+"/device", srv.URL+"/token", srv.URL+"/xbl", srv.URL+"/xsts", srv.URL+"/mc", srv.URL+"/profile"
	t.Cleanup(func() {
		msDeviceURL, msTokenURL, xblURL, xstsURL, mcLoginURL, mcProfileURL = old[0], old[1], old[2], old[3], old[4], old[5]
	})
	return polls
}

func TestAuthChain(t *testing.T) {
	polls := fakeAuth(t, 0, 200, 200)
	ctx := context.Background()
	if _, err := startDeviceLogin(ctx, "wrong-app"); err == nil {
		t.Fatal("an unknown app ID should be refused")
	}
	d, err := startDeviceLogin(ctx, "app-123")
	if err != nil || d.UserCode != "ABCD1234" || d.URL != "https://www.microsoft.com/link" {
		t.Fatalf("device login: %+v, %v", d, err)
	}
	ms, err := waitDeviceLogin(ctx, "app-123", d)
	if err != nil || *polls < 2 {
		t.Fatalf("should keep polling until approved: polls=%d err=%v", *polls, err)
	}
	acc, err := minecraftLogin(ctx, ms)
	if err != nil || acc.Name != "Steve" || acc.AccessToken != "MCTOKEN" || acc.RefreshToken != "REFRESH1" {
		t.Fatalf("login: %+v, %v", acc, err)
	}

	// A saved account with an expired session is refreshed silently.
	dir := t.TempDir()
	acc.Expires = time.Now().Add(-time.Hour)
	if err := saveAccount(dir, acc); err != nil {
		t.Fatal(err)
	}
	fresh, err := freshAccount(ctx, dir, "app-123")
	if err != nil || fresh.RefreshToken != "REFRESH2" || time.Until(fresh.Expires) < time.Hour {
		t.Fatalf("refresh: %+v, %v", fresh, err)
	}
	if again, _ := freshAccount(ctx, dir, "app-123"); again == nil || again.RefreshToken != "REFRESH2" {
		t.Fatal("refreshed account should be saved and reused")
	}
	// A revoked refresh token asks the player to sign in again.
	fresh.RefreshToken, fresh.Expires = "REVOKED", time.Now().Add(-time.Hour)
	saveAccount(dir, fresh)
	if _, err := freshAccount(ctx, dir, "app-123"); err != errSignInAgain {
		t.Fatalf("want errSignInAgain, got %v", err)
	}
	if _, err := freshAccount(ctx, t.TempDir(), "app-123"); err == nil {
		t.Fatal("no saved account should be an error")
	}
}

func TestAuthFailuresAreExplained(t *testing.T) {
	cases := []struct {
		name               string
		xerr               int64
		mcStatus, profStat int
		want               string
	}{
		{"child account", 2148916238, 200, 200, "child account"},
		{"no xbox profile", 2148916233, 200, 200, "no Xbox profile"},
		{"app id not approved", 0, 403, 200, "Mojang has to approve"},
		{"does not own the game", 0, 200, 404, "does not own Minecraft"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			fakeAuth(t, c.xerr, c.mcStatus, c.profStat)
			_, err := minecraftLogin(context.Background(), &msToken{AccessToken: "MS1", RefreshToken: "R"})
			if err == nil || !strings.Contains(err.Error(), c.want) {
				t.Fatalf("want error mentioning %q, got %v", c.want, err)
			}
		})
	}
}
