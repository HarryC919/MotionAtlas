# Course portfolio

Base the deliverables on the shipped functionality and observed evidence. The [project brief](../MotionAtlas_Project_Brief.md#3-course-requirements-provided-by-student) summarizes the instructor examples and the submission requirements.

The [demo and documents](../demo/README.md) are due together by **December 17, 2026**. [Project schedule](../IMPLEMENTATION_SEQUENCE.md#course-dates)

## Poster outline

Follow the approximately 600 × 900 mm portrait format of `Poster Example.pptx` and export a high-resolution PDF. Start with the title, author/course and problem. Follow with the system diagram, recording workflow and images of the running app. Give the thread responsibilities, bounded handoff and commit acknowledgement a central place. Report the test devices, method, measured results and remaining limitations. End with selected references.

## Manual outline

Follow the illustrated guide structure of `LightBreath User Guide.docx`. Include a cover, contents, installation, device/version support and permissions. Walk through Live, modes, Start/Pause/Resume/Stop, background notification, Atlas, Journeys, detail, statistics and implemented settings using the release labels and numbered steps. Include screenshots, expected results, common failure and recovery cases, deletion and applicable map/data privacy. Add a technical appendix on threads, synchronization, schema and observed tests. Include the full reference list and third-party acknowledgements. Verify Word layout, page numbers and contents before submission.

## Video and screenshot inventory

The [chapter list](../demo/README.md#video) follows the final cut. The instructor allowed text-to-speech in class, as recorded in the [demo notes](../demo/README.md#submission-checklist). The video uses Kokoro Heart narration and burned-in English subtitles. The app footage uses synthetic data. Road and Rail have separate field evidence. Air and Water have replay coverage only.

| Evidence | Location |
| --- | --- |
| Live views, units, recording, notification, pause and confirmed save | Guide figures 1–6 |
| Atlas, route gaps, offline display and interrupted journeys | Guide figures 7–10 and sections 5.2–5.3 |
| Statistics, date filters, sharing and settings | Guide figures 11–14 |
| Thread responsibilities, queue limits and observed execution | Guide figures 15–16, poster results and [evaluation log](../evaluation/README.md) |

## Submission checklist

Local review on December 15, 2026. Recheck the archive after any file changes.

- [x] [MotionAtlas_Demo.mp4](../demo/MotionAtlas_Demo.mp4) matches the approved SHA-256. The 163.904-second 4K video and stereo AAC audio decoded successfully. Sampled frames show the title, working app, subtitles and thread explanation.
- [x] [MotionAtlas_Poster.pdf](../demo/MotionAtlas_Poster.pdf) is a single portrait page, approximately 600 × 900 mm. The six selected references and thread diagram are visible. The 113 JVM tests, 73 connected tests, 47.57 km Rail trial and 535.75 ms writer delay agree with the evaluation log.
- [x] [MotionAtlas_User_Guide.docx](../demo/MotionAtlas_User_Guide.docx) opens in Word with 27 pages, 16 numbered figures, installation steps, troubleshooting, technical evidence and a full reference list.
- [x] All 34 contents entries match the heading pages recorded in the revised Word file. LibreOffice places section 3.3 (Installation Guide) on printed page 2. The submitted DOCX records page 3 for both the heading and the contents entry.
- [x] A clean `MotionAtlas_Source/` copy built the Debug app and instrumentation APK offline without a local AMap SDK or key. All 113 JVM tests passed. Lint reported 0 errors and 12 warnings. The connected results above come from the earlier OnePlus run.
- [x] Verified all 224 files in `MotionAtlas_Final_Project.zip` against the working tree after extraction. The MP4, PDF and DOCX appear once each at the archive root. The other 221 files under `MotionAtlas_Source/` include the Git configuration files, agent instructions, documentation, editable poster and all 45 tracked video production files. The archive excludes Git history, local credentials, private routes, signing files, SDKs, caches, build output and instructor examples.
