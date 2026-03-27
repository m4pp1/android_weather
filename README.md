mappy's weather widget



status

* really just made for my own use as a hobby project
* code is messy. support not guaranteed
* i haven't decided on a licensing model, so uh.. be cool (mail me)



intent

* aims to be simple widget which shows per-hour weather for the next few hours
* clicking the widget launches the 'activity'

  * more detailed breakdown of weather results
  * manual refresh and 'now' buttons at top
  * from the side bar:

    * choose current location (for activity and widget)
    * manage 'locations'

      * locations can come from 'current' (uses location permission, can be 'just once')
      * you can also paste a 'plus code' from google maps (bit of a mixed bag how good these are, see PlusCodeDialogClass)
      * to sanity check the lat/lon there is a 'show' button
    * preferences
* deliberately avoids tracking your current location (geofencing), as

  * how often should you fetch that, plus i have privacy concerns for keeping the permission
  * main issue: there isn't really an obvious way to show it anyway
  * it's useful to be able to get a (long) forecast in advance for somewhere you are going later (potentially without data service)



data sources

* uses open-meteo: good usage policy, aggregated sources, clean data



clone

* needs a recursive clone for loglib (which admittedly probably shouldn't be a release build dependency)
* git clone --recursive https://github.com/m4pp1/android\_weather



implementation notes

* since we want the widget to show data relative to the current (changing!) time, we use 'alarms' to refresh on the hour, see CreateWorker() in Cache.java
* cute thing about these alarms is they aren't called when your device is asleep. this can be a mixed blessing when you have an erratic data service
* needsCacheUpdate() will also decide whether we need to download new data from our weather server (see Query.java)
* i had a tonne of problems geting the alarms to work, hence loglib

