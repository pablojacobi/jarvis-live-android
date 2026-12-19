# MicroFrontend.cpp looks up ProcessOutput and its ([FI)V constructor by name
# from JNI, so they must survive shrinking if minification is ever enabled.
-keep class com.pablojacobi.jarvislive.ProcessOutput {
    <init>(float[], int);
    <fields>;
}
