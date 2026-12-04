# Course Portfolio Plan

Base the deliverables on the shipped functionality and observed evidence. The [project brief](../MotionAtlas_Project_Brief.md#3-course-requirements-provided-by-student) summarizes the instructor examples and the submission requirements.

After the December 12, 2026 Rail field trial, record the demo and prepare the poster, Word manual and remaining submission files. Submit the portfolio by December 17, 2026. Use the instructor examples for format and level of detail in the curve-graded submission. [Project schedule](../IMPLEMENTATION_SEQUENCE.md#course-dates)

## Poster outline

Follow the approximately 600 × 900 mm portrait format of `Poster Example.pptx` and export a high-resolution PDF. Start with the title, author/course and problem. Follow with the system diagram, recording workflow and images of the running app. Give the thread responsibilities, bounded handoff and commit acknowledgement a central place. Report the test devices, method, measured results and remaining limitations. End with selected references.

## Manual outline

Follow the illustrated guide structure of `LightBreath User Guide.docx`. Include a cover, contents, installation, device/version support and permissions. Walk through Live, modes, Start/Pause/Resume/Stop, background notification, Atlas, Journeys, detail, statistics and implemented settings using the release labels and numbered steps. Include screenshots, expected results, common failure and recovery cases, deletion and applicable map/data privacy. Add a technical appendix on threads, synchronization, schema and observed tests. Include the full reference list and third-party acknowledgements. Verify Word layout, page numbers and contents before submission.

## Video storyboard

- **0:00–0:10** Title page and one-sentence purpose in the student's voice.
- **0:10–1:00** Demonstrate a real walk, Live display, recording, the visible notification and saving.
- **1:00–1:30** Open the saved journey, inspect map segments and totals.
- **1:30–1:50** Show the Rail field trial if usable footage is available. Use clearly labeled simulations for modes without field footage.
- **1:50–2:20** Show diagnostics or a trace and explain what each observed worker did and when a save became durable.
- **2:20–2:40** Show the measured findings and limitations, then conclude.

Submit MP4 or M4V of at least one minute, with the student's recorded narration and matching subtitles. The video demonstrates the app and includes no bibliography. Preserve map attribution visible in the app and use footage captured safely.

## Screenshot inventory

- [ ] Live mode, units and fresh or weak signal state.
- [ ] Recording, paused and commit-confirmed states, including the Android notification.
- [ ] Journey list, detail and interrupted record when supported.
- [ ] Atlas with mode labels, gap rendering and required attribution, plus the offline fallback.
- [ ] Statistics date window and mode totals, with simulations identified wherever shown.
- [ ] Real debug worker names, queue counts or a redacted system trace.

## Submission checklist

- [ ] Verify `MotionAtlas_Demo.mp4` or `.m4v` playback, audio, title page, subtitles and duration.
- [ ] Verify `MotionAtlas_Poster.pdf` readability, evidence and selected citations.
- [ ] Verify `MotionAtlas_User_Manual.docx` in Word with screenshots, instructions and full references.
- [ ] Include `MotionAtlas_Source/` with source, resources, wrapper, setup guide, tests and distributable fixtures. Test the documented build from that source.
- [ ] Package all four deliverables within `MotionAtlas_Final_Project.zip`. Open and inspect the archive. Exclude caches, credentials, signing files, personal routes, generated build output and instructor examples. Include an APK only if requested by the instructor.
