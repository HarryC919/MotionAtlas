# MotionAtlas

## Opening
On foot, on rails, in the air or out at sea.
Meet MotionAtlas, your personal travel atlas for Android.

## Live
Before you start recording, take a look at the Live screen.
Choose Road, Rail, Air or Water, and the dial adapts to your activity.
The scale runs to twelve kilometers per hour for walking, and twelve hundred for flights.
A quick glance at the gauge shows your speed without saving a trip.
Open Data to check your altitude and see how accurate the GPS signal is.
Switch to Map to follow your position as you move along the route.
You can also choose different speed units for each activity.

## Recording
Tap Start to record. Watch the distance and time build.
Lock your screen. A foreground service keeps recording in the background.
You can pause right from the notification.
Resume when you're ready. Movement during the break stays out of your totals.
Tap Stop and confirm.
You'll see Journey saved only after the database commits the trip.

## The tunnel
What if you lose the signal while recording?
Your train slips into a tunnel. The GPS signal disappears.
Where did you go between those two readings?
MotionAtlas leaves a gap until the signal returns.
Your journeys stay on your phone, with no account or cloud sync.

## Explore
Filter your Atlas by date or mode to see where you've been.
Find a favorite journey in your history and open its route.
Compare speed and altitude along the way.
Add a note, or export the track as GPX or CSV.
Collect stamps in your Travel Passport.
Look back at a month in your Travel Calendar.
Then share the highlights as a poster, right from your phone.

## Under the hood
What happens between a location reading and a saved journey?
Four threads share the work.
The main thread draws the interface and sends commands without waiting.
The acquisition thread tags each location sample with its session generation.
Both feed one ordered inbox. Sixteen slots stay reserved for control events.
Only the processing thread changes journey state.
It checks fixes, calculates speed and distance, and marks gaps.
Immutable snapshots carry updates back to the display.
Points go to storage in batches of thirty two, or after five seconds.
With eight operations in flight, pressure can force a gap.
The storage thread writes each batch in order through Room.
Once the final transaction commits, an acknowledgement clears the way for Saved.

## Release
Four ways to travel. One private atlas.
Photo notes, GPX import and encrypted local backups are on the roadmap.
MotionAtlas is open source under the MIT license.
Download the Android APK now from GitHub Releases.
