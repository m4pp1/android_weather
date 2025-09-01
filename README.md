mappy's weather widget



* since we want the widget to show data relative to the current (changing!) time, we use alarms to refresh on the hour, see CreateWorker() in Cache.java
* needsCacheUpdate() will also decide whether we need to download new data from our weather server (see Query.java)
* i had a tonne of problems geting the alarms to work, consequently there is quite an involved Configure activity to get decent logging
* the Configure activity also gives us functional elements, such as managing locations



