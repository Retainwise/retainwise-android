# retainwise Android SDK: consumer ProGuard / R8 rules, merged into apps that use the library.
#
# The SDK uses no reflection, no serialization of its own classes and no JNI, so R8 may shrink and obfuscate it
# freely. These rules only keep the public API names readable in stack traces and keep the manifest-declared
# Activity (aapt already generates a keep rule for it; repeated here for clarity).

-keep class com.retainwise.ui.PermissionActivity { <init>(); }
-keepnames class com.retainwise.Retainwise
-keepnames class com.retainwise.RetainwiseEvent
-keepnames class com.retainwise.RetainwiseListener
