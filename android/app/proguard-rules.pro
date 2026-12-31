# Keep JNI entry points in MainActivity
-keep class com.zerogravity.android.MainActivity {
    native <methods>;
}

# Keep ContentBridge static methods invoked via JNI (native_bridge.cpp)
-keep class com.zerogravity.android.ContentBridge {
    public static *;
}
