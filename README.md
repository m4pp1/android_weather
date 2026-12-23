# Purpose
Minimal android widget to show weather for next few hours.

I use it to see when i can take the dog out ;)

Since it can store multiple locations and fetch days in advance, this is good if you are planning a journey to somewhere without good data service (eg. festivals)

## Widget view

![image](./preview-widget.png)

## Activity view
* Details for things which don't really fit on a widget and lets you see further ahead
* Manual refresh and 'now' buttons at top
* From the side bar:

  * Choose current location (for activity and widget)
  * Manage 'locations'

    * Locations can come from 'Current' (uses location permission, can be 'just once')
    * You can also Paste a 'plus code' from google maps (bit of a mixed bag how good these are, see PlusCodeDialogClass), or Search (recently favour this)
    * To sanity check the lat/lon there is a 'show' button (which opens Maps)

* From the bottom bar
  * Select columns (and ranges if you want bars)
  * Debugs

![image](./preview-activity.png)
![image](./preview-sidebar.png)
![image](./preview-botbar.png)

## Location edit/search

* Manage 'locations'

  * Locations can come from 'Current' (uses location permission, can be 'just once')
  * You can also Paste a 'plus code' from google maps (bit of a mixed bag how good these are, see PlusCodeDialogClass), or Search (recently favour this)
  * To sanity check the lat/lon there is a 'show' button (which opens Maps)

![image](./preview-locedit.png)
![image](./preview-locsearch.png)

## Configuration

* Manage refresh frequency and prefetch amount
* Configure widget elements

![image](./preview-config-global.png)
![image](./preview-config-widget.png)

# Beware
See https://github.com/m4pp1/public/blob/main/BEWARE.md

# Usage
* Add the widget to your home screen
* Click it to launch an activity which you can do further configuration from (see below)

# Intent
* Aims to be simple widget which shows per-hour weather for the next few hours
* Clicking the widget launches the 'activity' with more detail and configuration options
* Column data all comes from the same source, but includes some non-weather data (such as pollen count, uv, sunrise and sunset)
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

Beyond that, see app/build.gradle
* I deliberately try to keep the Android Studio version and min_sdk_version / compile_build_sdk_version requirements low
  to ease building (probably only min_sdk_version matters tbh)
* Keeping min_sdk_version requirements low and minimizing dependencies hopefully means it can run on as many devices
  as possible and keeps the apk size down
* Version number is embedded from version.txt, I use invcer "summary" to bump versions and create version notes.
  In the .py: I turn on debug, off checkLocalChanges and uncomment the sys.exit() to test this first
* If you want to make signed builds, keystore.properties needs data configured here
  ```
  storePassword=
  keyPassword=
  keyAlias=
  storeFile=<path to .jks>
  ```
  .github/workflows/android.yaml populates this from 'secrets'

# Implementation notes
* Since we want the widget to show data relative to the current (changing!) time, we use WorkManager to refresh the widget contents on the hour, but fetch forecasts at random offsets from a given number of hours (see WorkHelper use in Cache.java). WorkManager is preferable to Alarms as they don't wake the device from sleep, instead expired timers fire on wake. This can be a mixed blessing when you have an erratic data service - so prefetch in that case
* I had a tonne of problems getting the this to work, hence loglib
