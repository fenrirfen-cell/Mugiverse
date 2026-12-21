# Friends build — run 50865401719 (2026-12-21T18:18:48Z), commit 61c9f70
- Job status: success
- Tag: friends-beta-4
- Steps: build=success check=success post=success

## APK check output
```
package: name='com.fenrirread.app' versionCode='161853' versionName='1.1.0-beta.3-r853' platformBuildVersionName='17' platformBuildVersionCode='37' compileSdkVersion='37' compileSdkVersionCodename='17'
Comparing the signing key with fenrir-1.1.0-beta.3-r853
WARNING: A restricted method in java.lang.System has been called
WARNING: java.lang.System::loadLibrary has been called by org.conscrypt.NativeLibraryUtil in an unnamed module (file:/usr/local/lib/android/sdk/build-tools/37.0.0/lib/apksigner.jar)
WARNING: Use --enable-native-access=ALL-UNNAMED to avoid a warning for callers in this module
WARNING: Restricted methods will be blocked in a future release unless native access is enabled

WARNING: A restricted method in java.lang.System has been called
WARNING: java.lang.System::loadLibrary has been called by org.conscrypt.NativeLibraryUtil in an unnamed module (file:/usr/local/lib/android/sdk/build-tools/37.0.0/lib/apksigner.jar)
WARNING: Use --enable-native-access=ALL-UNNAMED to avoid a warning for callers in this module
WARNING: Restricted methods will be blocked in a future release unless native access is enabled

Friends server address found.
Signing key matches; Friends server address is inside.
```
## Errors / last lines of the Gradle build
```
...
Startup class not found: androidx.room.AutoClosingRoomOpenHelper
Startup class not found: androidx.room.CoroutinesRoom$Companion$createFlow$1$1$1
Startup method not found: void androidx.room.CoroutinesRoom$Companion$createFlow$1$1$1.<init>(androidx.room.RoomDatabase, androidx.room.CoroutinesRoom$Companion$createFlow$1$1$observer$1, kotlinx.coroutines.channels.Channel, java.util.concurrent.Callable, kotlinx.coroutines.channels.Channel, kotlin.coroutines.Continuation)
Startup method not found: kotlin.coroutines.Continuation androidx.room.CoroutinesRoom$Companion$createFlow$1$1$1.create(java.lang.Object, kotlin.coroutines.Continuation)
Startup method not found: java.lang.Object androidx.room.CoroutinesRoom$Companion$createFlow$1$1$1.invokeSuspend(java.lang.Object)
Startup class not found: androidx.room.CoroutinesRoom$Companion$createFlow$1$1$observer$1
Startup method not found: void androidx.room.CoroutinesRoom$Companion$createFlow$1$1$observer$1.<init>(java.lang.String[], kotlinx.coroutines.channels.Channel)
Startup class not found: androidx.room.CoroutinesRoom$Companion$createFlow$1$1
Startup method not found: void androidx.room.CoroutinesRoom$Companion$createFlow$1$1.<init>(boolean, androidx.room.RoomDatabase, kotlinx.coroutines.flow.FlowCollector, java.lang.String[], java.util.concurrent.Callable, kotlin.coroutines.Continuation)
Startup method not found: kotlin.coroutines.Continuation androidx.room.CoroutinesRoom$Companion$createFlow$1$1.create(java.lang.Object, kotlin.coroutines.Continuation)
Startup method not found: java.lang.Object androidx.room.CoroutinesRoom$Companion$createFlow$1$1.invoke(java.lang.Object, java.lang.Object)
Found 1242 other missing startup classes and methods

> Task :androidApp:lintVitalAnalyzeFullFast
> Task :androidApp:lintVitalReportFullFast
> Task :androidApp:lintVitalFullFast
> Task :androidApp:processFullFastJavaRes
> Task :androidApp:mergeFullFastJavaResource

> Task :androidApp:mergeDexFullFast
WARNING: D8: Unable to include all startup classes in classes.dex. Startup classes were distributed in: classes.dex, classes2.dex.

> Task :androidApp:l8DexDesugarLibFullFast
> Task :androidApp:compileFullFastArtProfile
> Task :androidApp:packageFullFast
> Task :androidApp:assembleFullFast
> Task :androidApp:createFullFastApkListingFileRedirect
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/build-1797876497571.json

[Incubating] Problems report is available at: file:///home/runner/work/Mugiverse/Mugiverse/build/reports/problems/problems-report.html

Deprecated Gradle features were used in this build, making it incompatible with Gradle 10.

You can use '--warning-mode all' to show the individual deprecation warnings and determine if they come from your own scripts or plugins.

For more on this, please refer to https://docs.gradle.org/9.6.1/userguide/command_line_interface.html#sec:command_line_warnings in the Gradle documentation.

BUILD SUCCESSFUL in 9m 58s
611 actionable tasks: 545 executed, 66 from cache
Configuration cache entry stored.
```
