# MotionAtlas Privacy Notice

Last updated December 13, 2026 · Android

MotionAtlas stores your journey history on your device. MotionAtlas has no account system, journey server or automatic cloud sync. The project does not sell your information or use it for advertising.

**Some location information can leave your device.** Android may use network services for positioning and place names. If you enable AMap, it can receive requests for the area you view. You also choose where exported files and shared posters go.

## When MotionAtlas uses location

- **Live preview.** With location permission, Live shows your position and movement. Approximate location may work when Android provides network positioning. The app may also read your last known position to center a map. Preview creates no journey.
- **Recording.** You start a journey from Live. Recording requires precise location and GPS. MotionAtlas uses Android location providers and may fall back to network positioning when GPS is weak. A location foreground service lets recording continue when you switch apps or lock the screen. MotionAtlas does not request the separate background location permission.
- **Pause and stop.** Pausing stops adding track points. Live can still show a preview while it is visible. To finish, choose **Stop and save** and confirm. If the app process ends unexpectedly, previously saved points may appear in an interrupted journey.

Notification permission lets MotionAtlas show recording controls, status, elapsed time or distance. You can change location and notification permissions in Android settings. Hiding notifications does not stop a recording.

## What MotionAtlas stores on your device

MotionAtlas keeps saved and interrupted journeys in an app-private database. Records can include the transport mode and subtype, timestamps, precise coordinates, location source, accuracy, speed, direction, altitude, gaps in the track, distance, duration and recording quality. Journey names, notes and start and end places are stored with the journey.

Statistics, personal records, passport stamps and calendar entries are calculated on the device from saved journeys. The app also saves preferences such as units, appearance, the last selected travel mode and your map choice. MotionAtlas disables Android backup and excludes the journey database from cloud backup and device transfer in its Android configuration.

## Services that may receive data

### Android positioning and place names

Android's location providers depend on your device and system settings. To label a journey, MotionAtlas may send the first and last recorded coordinates to the device's [Android Geocoder](https://developer.android.com/reference/android/location/Geocoder). The provider may process them on a remote server. Lookups can happen automatically when recording starts or ends, or when you choose **Edit details → Detect from GPS**.

**Automatic place lookup can run even when AMap is off.** There is no separate switch for it in this version. Editing or removing a place label does not change the recorded coordinates or undo a previous lookup.

### Optional AMap basemap

In builds with AMap, the basemap is off by default. If you choose **Agree and enable**, MotionAtlas uses the AMap 3D Map SDK from Beijing Autonavi Tuqiang Technology Co., Ltd. It passes positions and route geometry to the SDK for display. The app may preload the map around your last known position before you open the map view.

Map requests can reveal the area you are in or viewing. The SDK may also process app, device, network and sensor information. MotionAtlas disables the SDK's optional data collection setting. See the [AMap privacy policy](https://lbs.amap.com/pages/privacy/) for the provider's practices.

Turn off **Settings → Map → AMap basemap** to return to local route drawing. You can record and review journeys without enabling AMap.

## Exporting a journey

**Export GPX** and **Export CSV** write a file to the destination you choose in Android's file picker. A cloud storage provider may upload that file. Both formats can expose precise routes, timestamps and movement readings. GPX can also include your journey name, notes and place labels. The suggested filename can reveal the journey name and start time.

Review the file and its name before sharing. Removing place labels alone will not hide your home, workplace or other stops along the route.

## Sharing a statistics poster

**Statistics → Share statistics** generates a PNG summary image locally on your device from the currently visible Statistics selection. MotionAtlas does not upload the image, include third-party analytics or embed social-network SDKs.

The poster includes aggregated totals, mode highlights, lifetime Travel Passport stamps (even under a mode or date filter), personal record values and, when you turn on **Include Travel Calendar** (off by default), a monthly activity dot grid. It omits exact coordinates, route maps, start and end place names, custom journey names and notes, and writes standard PNG data without EXIF or GPS metadata.

Review the dates and stamps in the preview before you save or share.

- **Save Image** writes the PNG to your device's photo library (`Pictures/MotionAtlas`) through Android MediaStore without requesting broad storage permissions.
- **Share** writes a temporary PNG inside app-private cache and opens the Android Sharesheet with temporary read permission via `FileProvider` so you can choose a compatible receiving app. MotionAtlas checks for stale cache files the next time you open the preview or prepare another share. The receiving app controls its copy.

## Retention and deletion

Journeys remain on the device until you remove them. There is no automatic expiration.

- To remove one journey and its track points, open it in **Journeys** and confirm **Delete journey**.
- To remove all saved and interrupted journeys, finish any active recording, then confirm **Settings → Journey storage → Delete all journeys**.
- To remove preferences and other app-private data as well, clear MotionAtlas storage in Android settings or uninstall the app.

Deleting history updates Statistics. It does not erase exported files, copies held by others or information already processed by external providers. Delete saved posters from your photo library and exported copies at their destinations. Your photo library may sync saved images according to its own settings.

## Debug builds

Debug builds also keep up to ten local recording summaries for troubleshooting. These include recording times, transport modes, distances, point counts and performance measurements. They omit coordinates and are stored separately from journey history. Clearing app storage removes them. Release builds do not write these summaries.

## Questions

For general questions, [open a GitHub issue](https://github.com/HarryC919/MotionAtlas/issues/new). For private questions or privacy concerns, [email the maintainer](mailto:henghao2004@outlook.com). Keep private information out of public reports, including route files, coordinates, place names and screenshots that identify a journey.
