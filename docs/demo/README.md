# MotionAtlas demo and course portfolio

**Course ZIP:** Open the MP4, PDF and DOCX next to `MotionAtlas_Source/`. The links below use the repository layout. To restore those links after extraction, copy the three files into `MotionAtlas_Source/docs/demo/`. The video asset extraction script needs only the DOCX copied back alongside the editable poster.

[Watch or download the 4K demo](MotionAtlas_Demo.mp4) · [English subtitles](video-production/narration/narration.srt) · [User guide](MotionAtlas_User_Guide.docx) · [Poster PDF](MotionAtlas_Poster.pdf) · [Editable poster](MotionAtlas_Poster.pptx)

The approved MotionAtlas v1.1.0 demo runs for 2 minutes 44 seconds. It combines emulator recordings and synthetic examples with an animated explanation of the four recording threads. The English subtitles are burned into the video. The linked SRT is available for editing.

## Video

| Start | Chapter |
| --- | --- |
| 00:00 | Opening |
| 00:08 | Live modes, gauges, data, map and units |
| 00:38 | Recording, background controls and saving |
| 00:59 | A tunnel and a gap in the track |
| 01:16 | Atlas, journeys, charts, exports and statistics |
| 01:39 | Thread responsibilities and commit acknowledgement |
| 02:26 | Open source and Android release |

The MP4 uses H.264 at 3840 × 2160, 60 fps, BT.709 and stereo AAC at 48 kHz. Git LFS stores the video. If a checkout contains only a text pointer, install Git LFS and run the following from the repository root.

```sh
git lfs pull --include="docs/demo/MotionAtlas_Demo.mp4"
shasum -a 256 docs/demo/MotionAtlas_Demo.mp4
```

The approved file is 127,279,038 bytes. Its SHA-256 is `b953475b9329be0ce2e25ad216820e28d8462ef14f212de53fd34d06808d24b1`.

The [production workspace](video-production/README.md) contains the Remotion source, [production brief](video-production/Prompt.md), [storyboard](video-production/storyboard.md), [narration](video-production/narration/narration.md) and [asset inventory](video-production/asset-inventory.md). It is independent of the Android build.

## Supporting documents

| File | What to look for |
| --- | --- |
| [MotionAtlas_User_Guide.docx](MotionAtlas_User_Guide.docx) | Sections 3–4 cover installation and permissions. Section 5 walks through the app with screenshots. Section 6 covers recovery and privacy. Sections 7–8 document the implementation, tests and references. |
| [MotionAtlas_Poster.pdf](MotionAtlas_Poster.pdf) | Submission poster. One portrait page, approximately 600 × 900 mm. The left column shows the recording pipeline, the center explains thread ownership and app features, and the right presents measurements and limitations. |
| [MotionAtlas_Poster.pptx](MotionAtlas_Poster.pptx) | Editable source for the PDF. Keep this file outside the submission ZIP. |

The course poster describes the project. **Share statistics** in the app creates a separate PNG summarizing a user's travel history.

## Demonstration walkthrough

1. **Preview a journey.** Follow the [installation instructions](../../README.md#install-on-android), allow precise location while using the app and enable notification controls when prompted. On **Live**, choose **Road → Walk** and wait for a location fix. Previewing speed creates no journey.
2. **Record and save.** Tap **Start recording**. Show the notification, pause, then resume. Walk a short distance and confirm **Stop and save**. Wait for **Journey saved** before opening the result.
3. **Inspect the route.** Open **Journeys** to review distance, duration and charts. In **Atlas**, tap a route card to open its details. With AMap enabled and loaded, you can also tap the route itself. Show how the track breaks across a pause.
4. **Review statistics.** Filter **Statistics** by mode or date. Open **Share statistics** to preview the image. Travel Passport stamps cover all time. The optional calendar can reveal travel dates.
5. **Explain the threads.** Use the poster or the [recorded trace](../evaluation/README.md) to show how acquisition receives fixes, processing owns journey state and storage commits batches in order. The UI shows **Journey saved** only after storage confirms the final transaction.

The field trials covered Road and Rail. Label Air and Water examples as synthetic replay. **Replay a journey** is available in Debug builds. Use synthetic or consented, redacted footage and preserve map attribution. See the [privacy notice](../../PRIVACY.md) before sharing routes or exports.

## Submission checklist

The [course brief](../MotionAtlas_Project_Brief.md#3-course-requirements-provided-by-student) calls for four items in one ZIP. The instructor clarified in class that text-to-speech narration is allowed. The final demo uses the Kokoro Heart voice with matching English subtitles.

Use the [submission checklist](../portfolio/README.md#submission-checklist) for verification results and outstanding checks. Package the MP4, PDF and DOCX alongside `MotionAtlas_Source/` in `MotionAtlas_Final_Project.zip`. Keep the ZIP and staging copies outside version control.
