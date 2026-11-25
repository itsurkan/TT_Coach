---
name: voice-clips
description: Use when rendering/generating voice clips, adding a new coaching voice phrase, using ElevenLabs, or "озвучити фрази" — turns new phrases in poses_viewer/src/drill2d/voiceStyle.ts into mp3 clips + manifest entries the Android app plays.
---

# voice-clips — new phrase → ElevenLabs mp3 → manifest → app assets

Clips live in `app/src/main/assets/voice/<preset>/{manifest.json,<lang>/<clipKey>.mp3}` (`poses_viewer/public/voice` is a symlink to it). The app looks clips up by `clipKey(lang, text)`; a missing clip silently falls back to device TTS, so a phrase with no clip is a bug you will not see.

## Steps

1. **Add the phrase** to all 3 presets (`preset-playful`, `preset-efficient`, `preset-strict`) × EN+UK in `src/drill2d/voiceStyle.ts` (source of truth), port verbatim into Kotlin `VoicePresetCatalog`.
2. **API key:** env `ELEVENLABS_API_KEY`, else file `~/.config/elevenlabs/api_key` (create at elevenlabs.io/app/settings/api-keys; a TTS-only key is enough — `GET /v1/voices` returns 401, don't call it). NEVER print, `cat`, log or commit it; grep the staged diff for `sk_` before committing.
3. **Dry run first** (no key, no audio, no writes):
   `cd poses_viewer && TTS_PROVIDER=elevenlabs npx tsx scripts/generateVoiceClips.ts --dry-run preset-playful preset-efficient preset-strict`
   It must list ONLY the new phrases. If it lists more, stop and find out why.
4. **Render:** same command without `--dry-run`. Presets are passed as built-in ids (or a `<style>.voicestyle.json` path).
5. **Verify:** `afinfo` each new mp3 (decodes, 0.5–4 s, 1ch 44.1 kHz); manifests contain the keys; `npx vitest run src/drill2d` (voiceClipsGen asserts every voiced phrase has a manifest entry + mp3 in all 3 presets); `npx tsc -b --noEmit`; `./gradlew :app:testDebugUnitTest --tests "*VoiceClipManifestTest*"`; `./gradlew :shared:jvmTest --tests "*VoicePresetCatalogTest*" --tests "*VoiceClipKeysTest*"`.
6. **Rebuild/reinstall the Android app** — clips are bundled assets (`run-on-phone` skill).

## Guarantees and defaults

- **Incremental:** only phrases whose clipKey is absent from the preset manifest are synthesized; existing entries and mp3s are never rewritten (no voice drift, no wasted credits). The same phrase in several presets is rendered once per run and copied.
- Voice `TX3LPaxmHKxFdv7VOQHJ` (premade "Liam", matches existing clips), model `eleven_multilingual_v2`, `mp3_44100_128`; override via `ELEVEN_VOICE_ID` / `ELEVEN_MODEL_ID` (changing voice makes new clips sound different from old ones).

## Gotcha

`uniquePhrases` iterates every key in `set.cues`, NOT `VOICE_METRIC_KEYS` (`elbow_windup`/`elbow_work` are voiced but deliberately outside that list — do not "fix" the list). The old loop silently skipped `follow_through_angle_2d`/`stroke_speed`/`coil_ratio` and the elbow cues; those 12 phrases per preset (plus the 4 new elbow ones) were first rendered 2026-11-25.
