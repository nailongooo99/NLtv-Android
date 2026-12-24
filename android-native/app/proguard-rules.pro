# Keep the constructor called by AndroidViewModelFactory through reflection.
-keepclassmembers class com.rcst20.currentmusic.engine.OpenCtViewModel {
    public <init>(android.app.Application);
}
# Consumer keep rules of AndroidX, Media3, Coil, OkHttp and Material are merged automatically.
