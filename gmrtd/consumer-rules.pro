# gomobile's Java binding is called from native code by name, so R8 must keep it intact. These
# are the rules from the proguard.txt inside gmrtd.aar, narrowed to the binding's own package.
-keep class go.** { *; }
-keep class io.github.gmrtd.mobile.** { *; }
