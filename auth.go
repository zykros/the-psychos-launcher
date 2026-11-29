package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"time"
)

// Microsoft sign-in for Minecraft: Java Edition, using the device code flow
// (the player types a short code on microsoft.com; no password ever reaches
// this program).
//
// msClientID is the Azure application ID this launcher signs in as. It is
// public, not a secret, and is set at release build time. Mojang must have
// approved the ID for the Minecraft API or the last step is refused.
var msClientID = ""

// Overridable in tests.
var (
	msDeviceURL  = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
	msTokenURL   = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"
	xblURL       = "https://user.auth.xboxlive.com/user/authenticate"
	xstsURL      = "https://xsts.auth.xboxlive.com/xsts/authorize"
	mcLoginURL   = "https://api.minecraftservices.com/authentication/login_with_xbox"
	mcProfileURL = "https://api.minecraftservices.com/minecraft/profile"
)

const msScope = "XboxLive.signin offline_access"

// Account is the signed-in player. It is stored in account.json, readable
// only by the current user.
type Account struct {
	Name         string    `json:"name"`
	UUID         string    `json:"uuid"`
	AccessToken  string    `json:"accessToken"` // Minecraft session token
	Expires      time.Time `json:"expires"`
	RefreshToken string    `json:"refreshToken"` // Microsoft refresh token
}

func accountPath(dir string) string { return filepath.Join(dir, "account.json") }

func loadAccount(dir string) *Account {
	data, err := os.ReadFile(accountPath(dir))
	if err != nil {
		return nil
	}
	var a Account
	if json.Unmarshal(data, &a) != nil || a.RefreshToken == "" {
		return nil
	}
	return &a
}

func saveAccount(dir string, a *Account) error {
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return err
	}
	data, _ := json.Marshal(a)
	tmp := accountPath(dir) + ".tmp"
	if err := os.WriteFile(tmp, data, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, accountPath(dir))
}

var authHTTP = &http.Client{Timeout: 30 * time.Second}

// postJSON / postForm decode a JSON reply into out and return the HTTP
// status, so callers can interpret service-specific error bodies.
func doJSON(req *http.Request, out any) (int, error) {
	req.Header.Set("Accept", "application/json")
	req.Header.Set("User-Agent", userAgent)
	resp, err := authHTTP.Do(req)
	if err != nil {
		return 0, err
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
	if err != nil {
		return resp.StatusCode, err
	}
	if len(body) > 0 && out != nil {
		json.Unmarshal(body, out)
	}
	return resp.StatusCode, nil
}

func postForm(ctx context.Context, u string, form url.Values, out any) (int, error) {
	req, _ := http.NewRequestWithContext(ctx, "POST", u, strings.NewReader(form.Encode()))
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	return doJSON(req, out)
}

func postJSON(ctx context.Context, u string, in, out any) (int, error) {
	body, _ := json.Marshal(in)
	req, _ := http.NewRequestWithContext(ctx, "POST", u, bytes.NewReader(body))
	req.Header.Set("Content-Type", "application/json")
	return doJSON(req, out)
}

// DeviceLogin is what the player needs to finish signing in.
type DeviceLogin struct {
	UserCode string `json:"userCode"`
	URL      string `json:"url"`

	deviceCode string
	interval   time.Duration
	expires    time.Time
}

type msToken struct {
	AccessToken  string `json:"access_token"`
	RefreshToken string `json:"refresh_token"`
	Error        string `json:"error"`
	ErrorDesc    string `json:"error_description"`
}

func startDeviceLogin(ctx context.Context, clientID string) (*DeviceLogin, error) {
	var r struct {
		DeviceCode string `json:"device_code"`
		UserCode   string `json:"user_code"`
		URL        string `json:"verification_uri"`
		Interval   int    `json:"interval"`
		ExpiresIn  int    `json:"expires_in"`
		Error      string `json:"error"`
		ErrorDesc  string `json:"error_description"`
	}
	status, err := postForm(ctx, msDeviceURL, url.Values{"client_id": {clientID}, "scope": {msScope}}, &r)
	if err != nil {
		return nil, fmt.Errorf("could not reach Microsoft: %w", err)
	}
	if status != 200 || r.DeviceCode == "" {
		return nil, fmt.Errorf("Microsoft refused to start sign-in (%s). The launcher's Microsoft app ID may be wrong or not set up for public client flows", firstLine(r.Error, r.ErrorDesc, fmt.Sprint(status)))
	}
	if r.Interval < 1 {
		r.Interval = 5
	}
	return &DeviceLogin{UserCode: r.UserCode, URL: r.URL, deviceCode: r.DeviceCode,
		interval: time.Duration(r.Interval) * time.Second, expires: time.Now().Add(time.Duration(r.ExpiresIn) * time.Second)}, nil
}

// waitDeviceLogin polls until the player has entered the code.
func waitDeviceLogin(ctx context.Context, clientID string, d *DeviceLogin) (*msToken, error) {
	for {
		select {
		case <-ctx.Done():
			return nil, ctx.Err()
		case <-time.After(d.interval):
		}
		if time.Now().After(d.expires) {
			return nil, errors.New("the sign-in code expired; try again")
		}
		var t msToken
		_, err := postForm(ctx, msTokenURL, url.Values{
			"grant_type": {"urn:ietf:params:oauth:grant-type:device_code"}, "client_id": {clientID}, "device_code": {d.deviceCode}}, &t)
		if err != nil {
			continue // transient network trouble: keep waiting
		}
		switch t.Error {
		case "":
			if t.AccessToken != "" {
				return &t, nil
			}
		case "authorization_pending":
		case "slow_down":
			d.interval += 5 * time.Second
		case "authorization_declined":
			return nil, errors.New("sign-in was cancelled")
		case "expired_token":
			return nil, errors.New("the sign-in code expired; try again")
		default:
			return nil, fmt.Errorf("Microsoft sign-in failed: %s", firstLine(t.ErrorDesc, t.Error))
		}
	}
}

func refreshMicrosoft(ctx context.Context, clientID, refreshToken string) (*msToken, error) {
	var t msToken
	_, err := postForm(ctx, msTokenURL, url.Values{
		"grant_type": {"refresh_token"}, "client_id": {clientID}, "refresh_token": {refreshToken}, "scope": {msScope}}, &t)
	if err != nil {
		return nil, fmt.Errorf("could not reach Microsoft: %w", err)
	}
	if t.AccessToken == "" {
		return nil, errSignInAgain
	}
	return &t, nil
}

var errSignInAgain = errors.New("your Microsoft sign-in has expired; sign in again")

// minecraftLogin trades a Microsoft token for a Minecraft session and
// profile: Microsoft -> Xbox Live -> XSTS -> Minecraft services.
func minecraftLogin(ctx context.Context, ms *msToken) (*Account, error) {
	type xboxReply struct {
		Token         string `json:"Token"`
		DisplayClaims struct {
			Xui []struct {
				Uhs string `json:"uhs"`
			} `json:"xui"`
		} `json:"DisplayClaims"`
		XErr int64 `json:"XErr"`
	}
	var xbl xboxReply
	status, err := postJSON(ctx, xblURL, map[string]any{
		"Properties":   map[string]any{"AuthMethod": "RPS", "SiteName": "user.auth.xboxlive.com", "RpsTicket": "d=" + ms.AccessToken},
		"RelyingParty": "http://auth.xboxlive.com", "TokenType": "JWT"}, &xbl)
	if err != nil {
		return nil, fmt.Errorf("could not reach Xbox Live: %w", err)
	}
	if status != 200 || xbl.Token == "" || len(xbl.DisplayClaims.Xui) == 0 {
		return nil, fmt.Errorf("Xbox Live sign-in failed (%d)", status)
	}
	var xsts xboxReply
	status, err = postJSON(ctx, xstsURL, map[string]any{
		"Properties":   map[string]any{"SandboxId": "RETAIL", "UserTokens": []string{xbl.Token}},
		"RelyingParty": "rp://api.minecraftservices.com/", "TokenType": "JWT"}, &xsts)
	if err != nil {
		return nil, fmt.Errorf("could not reach Xbox Live: %w", err)
	}
	if status != 200 || xsts.Token == "" {
		switch xsts.XErr {
		case 2148916233:
			return nil, errors.New("this Microsoft account has no Xbox profile yet; sign in once at xbox.com to create one")
		case 2148916235:
			return nil, errors.New("Xbox Live is not available in this account's country or region")
		case 2148916236, 2148916237:
			return nil, errors.New("this account needs adult verification on xbox.com before it can play")
		case 2148916238:
			return nil, errors.New("this is a child account; an adult must add it to a Microsoft family first")
		}
		return nil, fmt.Errorf("Xbox Live authorization failed (%d)", status)
	}
	var mc struct {
		AccessToken string `json:"access_token"`
		ExpiresIn   int    `json:"expires_in"`
	}
	status, err = postJSON(ctx, mcLoginURL, map[string]string{
		"identityToken": "XBL3.0 x=" + xbl.DisplayClaims.Xui[0].Uhs + ";" + xsts.Token}, &mc)
	if err != nil {
		return nil, fmt.Errorf("could not reach Minecraft services: %w", err)
	}
	if status == 403 {
		return nil, errors.New("Minecraft refused this launcher's Microsoft app ID. Mojang has to approve the ID before it can sign players in")
	}
	if status != 200 || mc.AccessToken == "" {
		return nil, fmt.Errorf("Minecraft sign-in failed (%d)", status)
	}
	req, _ := http.NewRequestWithContext(ctx, "GET", mcProfileURL, nil)
	req.Header.Set("Authorization", "Bearer "+mc.AccessToken)
	var prof struct {
		ID   string `json:"id"`
		Name string `json:"name"`
	}
	status, err = doJSON(req, &prof)
	if err != nil {
		return nil, fmt.Errorf("could not reach Minecraft services: %w", err)
	}
	if status == 404 || prof.ID == "" {
		return nil, errors.New("this Microsoft account does not own Minecraft: Java Edition (or has not picked a player name yet)")
	}
	if mc.ExpiresIn <= 0 {
		mc.ExpiresIn = 3600
	}
	return &Account{Name: prof.Name, UUID: prof.ID, AccessToken: mc.AccessToken,
		Expires: time.Now().Add(time.Duration(mc.ExpiresIn) * time.Second), RefreshToken: ms.RefreshToken}, nil
}

// freshAccount returns the saved account with a session token that is
// valid for at least the next few minutes, refreshing it when needed.
func freshAccount(ctx context.Context, dir, clientID string) (*Account, error) {
	acc := loadAccount(dir)
	if acc == nil {
		return nil, errors.New("sign in with Microsoft first")
	}
	if time.Until(acc.Expires) > 10*time.Minute {
		return acc, nil
	}
	ms, err := refreshMicrosoft(ctx, clientID, acc.RefreshToken)
	if err != nil {
		return nil, err
	}
	if ms.RefreshToken == "" {
		ms.RefreshToken = acc.RefreshToken
	}
	fresh, err := minecraftLogin(ctx, ms)
	if err != nil {
		return nil, err
	}
	return fresh, saveAccount(dir, fresh)
}

func firstLine(candidates ...string) string {
	for _, s := range candidates {
		if s = strings.TrimSpace(s); s != "" {
			if i := strings.IndexAny(s, "\r\n"); i > 0 {
				s = s[:i]
			}
			return s
		}
	}
	return "unknown error"
}
