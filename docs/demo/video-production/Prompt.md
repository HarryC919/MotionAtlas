You are responsible for designing, implementing, and producing a professional product launch and promotional demonstration video for MotionAtlas, an open-source native Android mobility tracking application.

Work autonomously throughout the entire production process. You have access to the existing project repository. Inspect the actual project before making creative or technical decisions.

## Prompt-first production contract

For every revision, edit this public prompt first, then update the existing Remotion project to match it. Preserve the prompt and the corresponding source together. Document regeneration commands, required assets, fonts, tools, manual steps and output paths in the production README. Keep private paths and test hardware details out of the public recipe. Preserve prior review exports until the new cut is approved.

Before editing, apply these frontend skills to the current composition:
- frontend-design for hierarchy, visual identity and composition.
- frontend-slides in enhancement mode for a fixed 1920 × 1080 speaker-led stage, scaled uniformly. Keep the existing Remotion renderer. Inspect at 1280 × 720 and at phone width.
- impeccable polish for type, contrast, spacing, motion and rendered review after finishing.

Use only sanitized emulator footage or synthetic app screenshots. Never identify the real test phone in visuals, filenames shown on screen, narration, subtitles, credits or generation notes. Exclude hardware and manufacturer names, OS build details, process and thread IDs, notifications from personal accounts and identifiable routes. Logical worker labels T0–T3 are appropriate. Exclude all field trials, measured trip results, test summaries and benchmark claims from visuals, narration, subtitles and credits. Keep the product’s Rail mode and its normal controls in the demo. Review both text and embedded images.

# 1. Project Context

MotionAtlas is an open-source native Android application for measuring, recording, and exploring multimodal journeys across Road, Rail, Air, and Water.

Current version: v1.1.0
License: MIT License (Open Source)
Repository & Releases: github.com/HarryC919/MotionAtlas (signed Android APK `MotionAtlas-v1.1.0.apk` available on GitHub Releases for Android 10+ ARM devices)

Read the following files before starting:

- AGENTS.md
- README.md
- CHANGELOG.md
- PRIVACY.md
- docs/PROJECT_BRIEF.md
- docs/MotionAtlas_Project_Brief.md
- docs/ARCHITECTURE.md
- docs/IMPLEMENTATION_SEQUENCE.md
- docs/evaluation/README.md
- docs/portfolio/README.md
- docs/demo/README.md
- docs/demo/MotionAtlas_Poster.pptx
- docs/demo/MotionAtlas_User_Guide.docx
- Relevant Kotlin source files and UI resources

The existing poster and user guide contain screenshots, architecture diagrams, branding, and technical explanations. Extract and reuse these assets where appropriate.

Use the implementation to verify features. Consult evaluation records only for internal fact-checking. Resolve inconsistencies before presenting claims.

# 2. Objective

Produce a polished, cinematic, high-impact software product launch and promotional video—combining the appeal of a modern commercial app introduction with a crisp, credible engineering showcase.

Adopt a clean product-introduction and commercial advertisement tone rather than an academic report or presentation.

Do NOT include personal self-introductions (no speaker name, no "Hi, I'm...") and do NOT include university or course metadata (no university name, no course code, no "final project" labels).

The video must showcase both the user-facing experience and the underlying multithreaded engineering architecture, while also highlighting that MotionAtlas is open source on GitHub with a ready-to-install Android APK on GitHub Releases.

Avoid creating a conventional narrated PowerPoint presentation or academic project report.

# 3. Core Requirements

- MP4 or M4V format.
- At least one minute long.
- Target duration: approximately 2 minutes 30 seconds. Let the narration set the pace without padding the cut.
- Include a clean product title opening (without personal or course metadata).
- Demonstrate the working application.
- Include natural English promotional/product-launch narration, synchronized English subtitles, and a subtle, modern instrumental background music track (BGM).
- Highlight the open-source GitHub repository (`github.com/HarryC919/MotionAtlas`) and downloadable signed Android APK (`MotionAtlas-v1.1.0.apk` via GitHub Releases).
- Do not include a bibliography or reference slide.
- Explicitly explain what task is assigned to each thread in the multithreaded architecture.
- Make the video engaging, modern, innovative, and informative.

Keep the narration audio cleanly replaceable by a human voiceover and keep the BGM cleanly adjustable or replaceable.

# 4. Technical Architecture

Preferred production stack:

- Remotion
- React
- TypeScript
- FFmpeg
- SVG for editable diagrams and motion graphics
- Android Emulator and ADB for authentic application recordings
- Local Python scripts where useful for asset extraction and processing

Create an independent video production workspace under:

docs/demo/video-production/

Keep it isolated from the Android application's Gradle configuration.

Provide a reproducible video project with reusable components, centralized design tokens, configurable scene durations, replaceable narration tracks, and a straightforward rendering command.

Use programmatic animation wherever possible to ensure precise control over typography, pacing, transitions, and technical diagrams.

Do not modify the Android application, existing poster, user guide, or other project documentation without my explicit approval.

Do not commit or push anything to Git.

Do not purchase services, consume paid external APIs, upload private project files, or use credentials without authorization.

# 5. Visual Direction

Apply studio-grade editorial and industrial-instrument design principles (inspired by precision cartographic instrumentation, Swiss typographic grids, Apple product launches, and Google Material Design) rather than generic SaaS card templates.

Maintain MotionAtlas's own visual identity.

Use one light cartographic theme throughout all seven scenes, including the opening, transitions, architecture diagram, subtitles and closing. Keep the canvas paper white (#F7F9FC), headings and primary routes Duke Blue (#012169), body text dark ink (#17263D) and secondary labels slate (#465971). Use faint contour lines and restrained mode accents on light surfaces (Road #126842, Rail #1455A0, Air #7040A0, Water #945100). Use dark text on a light subtitle backing. Check contrast on the rendered frames. Avoid dark interstitials, black fades and split light/dark layouts.

Typography follows the role of the text:
- Calligraphic script (Snell Roundhand or Apple Chancery) for the short opening and closing tagline only.
- Serif (STIX Two Text) for narrative headlines.
- Sans serif (SF Pro Display, Helvetica Neue or equivalent) for the MotionAtlas wordmark, readable explanations, controls, subtitles and tabular figures. Keep code identifiers distinct.
- Maintain contrast and legibility on projection. Preserve safe areas and avoid decorative text competing with app screens.

Visual treatment:
- Give authentic screenshots room to breathe. Use authentic light-mode screens throughout. Preserve native colors and aspect ratios. Recapture missing light-mode views in the emulator instead of recoloring screenshots.
- Animated route lines, calibrated gauges, and transportation symbols
- Precision hardware-schematic multithreaded diagrams where every animated signal dot travels strictly along the exact orthogonal polyline path of its arrow and strictly matches that arrow's color
- Subtle, purposeful motion throughout

Avoid:
- Generic SaaS card stacks (identical rounded white rectangles with colored left borders and soft grey shadows)
- Repetitive template chrome (ALL-CAPS eyebrows on every slide, corner pills everywhere, middle-dot meta clutter)
- Generic AI-generated interface mockups
- Excessive gradients or neon effects
- Random decorative particles
- Overly dramatic transitions
- Long static slides or dense paragraphs on screen
- Fake GPS measurements or fabricated application behavior
- Reproducing another company's branded assets

The final result should feel intentionally art-directed, distinctive, and studio-edited.

# 6. Proposed Storyboard

You may refine the timing after reviewing the project and drafting the narration.

## Scene 1 — Opening

Create a cinematic, Apple/Google product-launch style opening.

Introduce:
- MotionAtlas application icon
- MotionAtlas
- Crisp product tagline (e.g., "Every Journey. Honestly Measured." / "Multimodal Mobility Tracking for Android")
- Open-source v1.1.0 product badge (`Open Source · Android 10+ · v1.1.0`)

Do NOT include personal self-introductions, author name, university name, or course information.

Animate four transportation modes converging into the MotionAtlas identity.

Establish the video's visual language and background music immediately.

## Scene 2 — Live Experience

Demonstrate the actual application.

Show:
- Road, Rail, Air, and Water
- Transport subtypes
- Mode-specific speedometer scales
- Live Gauge
- Live Data
- Live Map
- GPS accuracy
- Speed and altitude
- Personalized speed units

Use smooth transitions between authentic application screens.

Highlight that previewing speed does not create a journey.

## Scene 3 — Recording a Journey

Show the complete recording lifecycle:

- Start recording
- Active recording
- Live distance and duration
- Foreground service notification
- Background recording
- Pause
- Resume
- Stop and save
- Journey saved confirmation

Explain that paused intervals do not contribute to recorded movement and that the application confirms saving only after the final database transaction succeeds.

Use authentic screen recordings whenever possible.

## Scene 4 — The Tunnel

Introduce the motivation through a short visual story involving everyday travel.

Show the challenges of:
- Tracking different transportation modes
- GPS signal loss
- Maintaining accurate journey history
- Background recording
- Understanding personal mobility patterns

Use an animated route entering a tunnel and demonstrate why missing GPS data should create a visible gap.

Introduce MotionAtlas as a local-first solution.

Avoid unsupported comparisons with commercial competitors.

## Scene 5 — Exploring Personal Mobility

Demonstrate:
- Atlas
- Route visualization
- Mode and date filters
- Gap-preserving routes
- Journeys history
- Journey details
- Speed and altitude charts
- Journey editing
- GPX and CSV export
- Statistics
- Travel Passport
- Travel Calendar
- Statistics poster sharing

Prioritize a coherent user journey over listing every feature.

Make the statistics poster sharing feature a visually memorable moment.

## Scene 6 — Multithreaded Architecture

This is the most important technical scene.

Create a fully animated architecture diagram explaining the actual implementation.

Show four primary execution contexts:

T0 — Main Thread
- Compose UI rendering
- Android lifecycle
- Permission handling
- Notification updates
- Non-blocking command submission

T1 — Acquisition Thread
- HandlerThread
- LocationManager
- GNSS and network fallback
- Immutable location samples
- Generation tokens

T2 — Processing Thread
- Dedicated processing thread
- Exclusive session state ownership
- Location validation
- Distance and speed calculation
- Segment boundary detection
- Batch creation
- Immutable UI snapshots

T3 — Storage Thread
- Dedicated storage thread
- Room and SQLite transactions
- Ordered writes
- Durable checkpoints
- Commit acknowledgements

Animate location samples, control commands, batches, and commit acknowledgements moving strictly along the exact orthogonal SVG arrow paths of the actual processing pipeline, with every animated dot strictly matching its connector arrow's color (emerald for T1→Inbox fixes, teal for T0→Inbox commands, amber/yellow for Inbox→T2 dequeues and T2→Storage FIFO→T3 writes, violet for T3→SQLite and Commit ACKs, cobalt for StateFlow snapshots).

Illustrate:
- Bounded FIFO queues
- 272-slot inbox
- Maximum 256 queued location samples
- 16 reserved control slots
- 32-point or five-second batching
- Maximum eight in-flight storage operations
- Backpressure handling
- Final commit acknowledgement

Check all details against the source code before implementation.

End the schematic with the commit acknowledgement. Keep the focus on how the app works. Omit trace timelines, process logs, test counts, benchmark dashboards and stress comparisons.

## Scene 7 — Closing & Open-Source Release

Transition directly from the final commit acknowledgement to the release message. Remove the former rail trial from the active composition, narration playlist, subtitles and timing configuration. Move the former closing into slot seven and regenerate all cue times, chapter references and the music ending. Check that no obsolete audio, blank interval or replacement results segment remains.

Close like a polished software launch spot with a clear call to action:

- Summarize MotionAtlas's key product strengths:
  - Multimodal tracking across Road, Rail, Air, and Water
  - Local-first privacy with zero accounts or cloud sync
  - Background-resilient foreground recording
  - Four-thread bounded pipeline architecture
  - Personal Atlas, Travel Passport & shareable 1080 px posters
- Highlight that MotionAtlas is **open source on GitHub** (`github.com/HarryC919/MotionAtlas`, MIT License) with a **signed Android APK** (`MotionAtlas-v1.1.0.apk`) ready to download from **GitHub Releases** for Android 10+ devices.
- Briefly note upcoming roadmap highlights (GPX import, photo notes, encrypted local backup).
- Conclude with a polished MotionAtlas logo lockup and download/open-source badge—no personal bio or course labels.

Include a concise AI-assistance acknowledgement in the closing footer:

AI models used in this project:
GPT-6.3-Astra, Gemini-4-Neon & Kimi-K3.1-Pro.

Do not add a bibliography.

# 7. Application Footage and Assets

Inspect existing assets before creating new ones.

Extract relevant media from:
- docs/demo/MotionAtlas_User_Guide.docx
- docs/demo/MotionAtlas_Poster.pptx
- Android resources
- Existing synthetic replay fixtures

Use the Android Emulator and ADB to capture additional authentic application interactions where necessary.

Prefer an Android 17 emulator with a modern portrait phone configuration.

You may use existing Debug replay features and synthetic datasets to populate demonstrations.

Never use fabricated UI screenshots as evidence of implemented features.

Never expose:
- Private coordinates
- Personal journey traces
- API keys
- Signing credentials
- Personal notifications
- Private account information

Preserve required AMap attribution whenever its map is shown.

Do not install or modify applications on my physical phone without my approval. If a fresh physical-device installation is necessary, follow the repository's AGENTS.md instructions.

# 8. Narration and Audio

Write a sleek, engaging English product-launch narration script in a modern software advertisement / keynote showcase style (direct, evocative, audience-focused—no personal self-introduction, no first-person academic report phrasing, and no university or course references).

Target approximately 135–155 spoken words per minute.

The narration should:
- Sound confident, modern, and cinematic—like an Apple or Google software feature film
- Hook the viewer immediately with the travel experience and core product promise
- Connect every feature demonstration directly to a tangible user benefit
- Explain the multithreaded engineering cleanly and impressively without sounding like a dry lab report
- Highlight the open-source GitHub release and ready-to-install Android APK naturally in the finale
- Stay factual—never invent capabilities or exaggerate unverified claims
- Avoid repetitive AI-style sentence structures and dense jargon lists

Generate:

- narration.md
- narration.srt
- A scene-by-scene recording guide
- A replaceable narration audio directory
- Timing configuration for individual narration segments

If temporary text-to-speech is available locally, use it to produce a preview.

Keep the final narration replaceable by a human voiceover without rebuilding the entire video manually.

Include a subtle, modern, royalty-free instrumental background music track (BGM)—composed/synthesized locally with zero copyright risk—mixed cleanly under the narration (gentle ducking/low level around -22 to -26 dB under speech, swelling slightly on opening/closing beats) so speech remains crystal clear while elevating the video's commercial polish. Keep the BGM toggleable and replaceable in configuration.

# 9. Output Specifications

Use measured narration lengths to generate scene boundaries. Render a versioned preview and a separate 4K review master. Keep the final submission path unused until approval.

Final video (verified against course requirements: MP4/M4V with no upper resolution cap):
- Resolution: 3840 × 2160 (4K UHD, rendered natively at 2× vector DPI via Remotion `--scale=2`)
- Aspect ratio: 16:9
- Frame rate: 60 fps
- Codec: H.264 (BT.709, `+faststart`)
- Pixel format: yuv420p
- Audio: AAC, 48 kHz stereo (narration + smoothly ducked BGM)
- English burned-in subtitles
- Separate editable SRT file
- Studio-grade visual clarity suitable for 4K displays and classroom projection

Subtitles must remain readable, synchronized, and clear of important UI controls.

Use a consistent safe area throughout the video.

# 10. Required Deliverables

Create the following structure, adjusting implementation details where necessary:

docs/demo/video-production/
├── README.md
├── package.json
├── src/
│   ├── components/
│   ├── scenes/
│   ├── animations/
│   ├── theme/
│   └── config/
├── public/
│   ├── screenshots/
│   ├── recordings/
│   ├── diagrams/
│   ├── audio/
│   └── branding/
├── scripts/
├── narration/
│   ├── narration.md
│   ├── narration.srt
│   └── recording-guide.md
├── storyboard.md
├── asset-inventory.md
└── output/

Provide:
- Complete editable source code
- Dependency lockfile
- Installation instructions
- Preview command
- Render command
- Narration replacement instructions
- Asset provenance and licensing notes
- Low-resolution preview video
- Full-resolution review video

Reserve the final submission filename for the approved version:

docs/demo/MotionAtlas_Demo.mp4

Keep generated dependencies, rendering caches, temporary files, and intermediate videos excluded from Git.

# 11. Quality Assurance

Before declaring completion:

1. Render and inspect every scene.
2. Review representative frames and every scene transition.
3. Check for clipped text, overflow, overlapping elements, and unreadable labels.
4. Verify that every application screenshot preserves its aspect ratio.
5. Verify all technical claims against the source code.
6. Confirm the seven-scene cut goes straight from the architecture diagram to the release, with no trial data, test claims or leftover trial audio or captions. Verify that synthetic demo readings are never presented as field evidence.
7. Check that every scene and transition retains the light palette, including phone screens and subtitles.
8. Check narration and subtitle synchronization.
9. Check audio levels and speech intelligibility.
10. Use FFprobe to verify the final video format, duration, resolution, and frame rate.
11. Confirm that no private or sensitive information is visible.
12. Confirm that the video can be rendered again from the documented commands.
13. Confirm that the three AI model names are spelled exactly as supplied.
14. Confirm that the original Android application and existing portfolio documents remain unchanged.

Fix discovered issues independently before reporting completion.

# 12. Working Instructions

Proceed in the following order:

- Phase 1: Inspect the repository and inventory existing assets.
- Phase 2: Develop the storyboard and English narration.
- Phase 3: Establish the visual system and reusable animation components.
- Phase 4: Capture authentic application footage and prepare assets.
- Phase 5: Implement all scenes.
- Phase 6: Render a low-resolution preview and inspect it.
- Phase 7: Refine the animation, timing, and visual hierarchy.
- Phase 8: Render the full-resolution review version.
- Phase 9: Perform final quality assurance and document the production workflow.

Work autonomously and continuously.

Do not stop after writing a plan, creating a storyboard, or initializing a Remotion project. Continue through implementation, rendering, inspection, and refinement.

Only interrupt me when a genuine decision, missing personal recording, permission, or technical blocker requires my involvement.

If my own narration has not yet been provided, complete the entire visual production using temporary narration or timed placeholders and deliver a fully reviewable preview.

Communicate with me in Chinese. Keep all video content, narration, subtitles, code comments, and project documentation in English.

The highest priorities are factual accuracy, authentic application demonstrations, professional visual quality, and a compelling explanation of multithreading.

## Review cut 01

Deliver only the 1280 × 720 preview pending approval. Label synthetic readings, crop coordinate fields and unrelated notifications, and use measured line timings for the temporary voice. Route storage acknowledgements through the inbox.

## Review cut 02

Keep the contour layer behind the schematic. Separate the two tunnel labels, reveal the second with the returning route, and isolate chapter stacking during transitions. Keep screen crops clear of partial headings. Clarify the scope of network fallback. Preserve the first preview.

## Review cut 03

Follow Opening, Live, Recording, The Tunnel, Explore, Under the Hood and Release. Use STIX Two Text for all narrative headlines. Keep the wordmark, script tagline and other sans-serif text unchanged. End Live with “You can also choose different speed units for each activity.” End the release narration with “Download the Android APK now from GitHub Releases.” Replace the system voice with local neural speech. Compare voices on identical copy. Preserve both earlier previews and render only 720p until approval.

## Review cut 04

Keep Heart. Ease into Live before showing the four modes. Give each Live view a longer spoken line and match the dwell time to that line. Connect the saved trip to the tunnel with one question about losing the signal while recording. Time the tunnel graphics to the new narration. Use “On the roadmap:” in the release frame and pronounce MIT as one compact sequence of three letters. Render only a new 720p preview.

## Review cut 05

Keep the Road screen still throughout the Live introduction. Begin playback at “Choose Road” and synchronize the three subsequent mode changes with Heart saying Rail, Air and Water. Hold Water through the explanation of the dial. Preserve the rest of cut 04, including its soundtrack, captions and duration. Export only a versioned 720p preview.

## Approved 4K export 06

Change only the first Live headline from “Before you go” to “Before you start”. Preserve the approved cut 05 timing, mode selections, narration, music and subtitles. Render the 3840 × 2160 master at 60 fps directly, retaining all earlier previews.
