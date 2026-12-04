// Everything a player can change in the shader options screen.
// The value after a name is the default; the list in brackets is what the screen offers.

#define STYLE 0                  // [0 1] 0: soft and natural, smooth light and hazy distance. 1: anime, ink lines and banded light
#if STYLE == 0
#define SOFT
#endif

#define OUTLINES                 // Ink lines round shapes
#define OUTLINE_STRENGTH 0.75    // [0.25 0.5 0.75 1.0]
#define OUTLINE_WIDTH 1.0        // [1.0 1.5 2.0]
#define OUTLINE_CREASES          // Fainter lines where two faces of a shape meet
#define CEL_SHADING              // Light falls in clean bands
#define CREATURE_EDGES           // Soft style: a thin shadow round creatures, so they stand out from the sky
#define RIM_LIGHT                // A bright edge on creatures against the light

#define SHADOW_SOFTNESS 1.0      // [0.5 1.0 2.0]
#ifdef SOFT
#define SHADOW_TAPS 10
#else
#define SHADOW_TAPS 6
#endif
#define SUN_RAYS                 // Shafts of light
#define SUN_RAY_STRENGTH 1.0     // [0.5 0.75 1.0 1.5 2.0]
#define HELD_LIGHT               // A torch in the hand lights the way

#define CLOUDS                   // Painted clouds
#define CLOUD_STEPS 12           // [6 8 12 16 24]
#define CLOUD_COVER 1.0          // [0.6 0.8 1.0 1.2 1.4]
#define BIG_MOON                 // A large moon
#define SHOOTING_STARS
#define SKY_CREATURES            // Dragons and other creatures cross the sky now and then
#define CREATURE_RATE 0.25       // [0.1 0.25 0.5 1.0] How often: the share of every 100 seconds that has one
#define CREATURE_SCALE 1.0       // [0.4 0.6 0.8 1.0 1.25 1.5] How big they are: 1.0 is huge, 0.4 a far-off shape
#define CONSTELLATIONS           // Star pictures in the night sky, four each night

#define WATER_REFLECTIONS        // The world mirrored in water
#define WATER_FOAM               // A white line where water meets land
#define WATER_WAVES 1.0          // [0.0 0.5 1.0 1.5]

#define WAVING_PLANTS
#define WIND_SPEED 1.0           // [0.5 1.0 1.5 2.0]

#define BLOOM
#define BLOOM_STRENGTH 1.0       // [0.5 0.75 1.0 1.25 1.5 2.0]
#define SOFT_GLOW 1.0            // [0.0 0.5 1.0 1.5] The dreamy haze of a painted background
#define SATURATION 1.0           // [0.8 0.9 1.0 1.1 1.2 1.3]
#define BRIGHTNESS 1.0           // [0.8 0.9 1.0 1.1 1.2]
#define VIGNETTE
#define FXAA

const int shadowMapResolution = 2048;   // [1024 2048 3072 4096]
const float shadowDistance = 160.0;     // [96.0 128.0 160.0 192.0 256.0]
const float sunPathRotation = -28.0;    // [-40.0 -28.0 -15.0 0.0 15.0 28.0 40.0]
const bool shadowHardwareFiltering = true;
const float shadowIntervalSize = 2.0;
const float ambientOcclusionLevel = 1.0;
const int noiseTextureResolution = 256;
const float wetnessHalflife = 200.0;
const float drynessHalflife = 100.0;
const float eyeBrightnessHalflife = 6.0;

/*
const int colortex0Format = RGBA16F;
const int colortex1Format = RGBA16;
const int colortex2Format = RGBA8;
const int colortex3Format = RGBA16F;
const bool colortex1Clear = true;
const bool colortex2Clear = true;
const vec4 colortex2ClearColor = vec4(0.0, 0.0, 0.0, 0.0);
*/

// What a surface is, kept in the third picture's last channel.
#define MAT_DEFAULT 0
#define MAT_PLANT 1
#define MAT_LEAVES 2
#define MAT_ENTITY 3
#define MAT_HAND 4
#define MAT_LAVA 5
#define MAT_WATER 20
#define MAT_PRELIT 30
#define MAT_BEAM 31
