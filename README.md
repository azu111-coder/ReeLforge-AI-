# ReelForge AI

Android-first production studio focused exclusively on Instagram Reels.

## Product direction
One brief should eventually become an original, finished vertical video: research, script, storyboard, visuals, narration, music, captions, edit and MP4 export.

## Current MVP 0.3
- Android studio navigation: Create, Projects, Trend Radar and Settings.
- Offline storyboard draft with scene timing, narration placeholders, visual direction and captions.
- Edit each scene's title, narration, visual description and on-screen caption.
- Save and reopen projects locally on the device using app-private preferences.
- Export the current script/storyboard as text through Android's share sheet.
- User-triggered topic research through the public Russian Wikipedia API, with excerpts and direct source links.\n- Research references are saved with the local project.\n- No paid API or server is required for these local functions.

## Important limitations
This version is not yet a connected generative AI writer. The offline script engine uses structured drafting templates. It does not independently verify facts across multiple sources, fetch live Instagram metrics, generate images/video/music or render MP4. Topic research currently searches Russian Wikipedia only. This is a starting reference, not comprehensive fact-checking. Wikipedia text is CC BY-SA; users should retain source attribution and follow the license when reusing text. Trend Radar currently shows clearly labelled idea categories, not measured trends. Documentary claims must be researched and checked before publication.

## Roadmap
1. Stabilize and verify Android builds on real devices.
2. Add provider-independent research and language-model adapters, with optional free/local providers.
3. Add source-linked fact checking and scene-level regeneration.
4. Add offline/available-device text-to-speech and audio mixing.
5. Build a vertical 9:16 media timeline and MP4 renderer using legally usable assets.
6. Connect permitted trend data sources; distinguish observed metrics from estimates.
7. Add optional video-generation adapters only where costs and licenses are transparent.

## Cost principle
Keep development and the core workflow usable without mandatory paid APIs. Cloud video generation and large-scale hosted inference cannot honestly be promised as permanently free; optional paid capacity must be separated from the free local core.
