package it.stark.duckbomb;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

public class StarkApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Thread.UncaughtExceptionHandler previous=Thread.getDefaultUncaughtExceptionHandler();
        if (previous!=null) Thread.setDefaultUncaughtExceptionHandler((thread,error)-> {
            try { SystemLogStore.record(this,"APPLICATION","Uncaught exception",error); }
            catch (Throwable ignored) { /* preserve Android crash handling */ }
            finally { previous.uncaughtException(thread,error); }
        });
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityResumed(Activity a) {
                StarkPreferences.applyDisplay(a);
            }
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }
}
