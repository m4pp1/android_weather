# Purpose
Minimal android widget to show weather for next 8 hours.

I use it to see when i can take the dog out ;)

Since it can store multiple locations and fetch days in advance, this is good if you are planning a journey to somewhere without good data service (eg. festivals)

![image](./widget.png)

![image](./activity.png)

# Beware
See https://github.com/m4pp1/public/blob/main/BEWARE.md

# Usage
* Add the widget to your home screen
* Click it to launch an activity which you can do further configuration from (see below)

# Intent
* Aims to be simple widget which shows per-hour weather for the next few hours
* Clicking the widget launches the 'activity'

  * More detailed breakdown of weather results
  * Manual refresh and 'now' buttons at top
  * From the side bar:

    * Choose current location (for activity and widget)
    * Manage 'locations'

      * Locations can come from 'current' (uses location permission, can be 'just once')
      * Lou can also paste a 'plus code' from google maps (bit of a mixed bag how good these are, see PlusCodeDialogClass), or search
      * To sanity check the lat/lon there is a 'show' button
    * Preferences
 
* Deliberately avoids tracking your current location (geofencing), as

  * How often should you fetch that, plus i have privacy concerns for keeping the permission
  * Main issue: there isn't really an obvious way to show it anyway on the widget
  * It's useful to be able to get a (long) forecast in advance for somewhere you are going later (potentially without data service)

# Data sources
* Uses open-meteo: good usage policy, aggregated sources, clean data

# Downloading APKs
* GitHub actions is building me apks on demand
* You can download these from 'Tags' (on mobile this is in the ... menu to the right of 'Code')
* There is a list of releases, click the version number of the latest
* Scroll past all the technobabble
* Click the apk at the bottom
* Android will warn it may be harmful, fair play
* Before installing it will scan it for you. Yay!

# Build your own
Needs a recursive clone for loglib (which admittedly probably shouldn't be a release build dependency)
```
git clone --recursive https://github.com/m4pp1/android_weather
```

# Implementation notes
* Since we want the widget to show data relative to the current (changing!) time, we use WorkManager to refresh on the hour and fetch the forecast, see WorkHelper use in Cache.java
* Cute thing about this is they aren't called when your device is asleep. This can be a mixed blessing when you have an erratic data service
* I had a tonne of problems getting the this to work, hence loglib
