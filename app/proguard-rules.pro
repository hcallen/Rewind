# Sidestream: classes passed between screens are Serializable; keep their fields.
-keepclassmembers class app.rewind.** implements java.io.Serializable { *; }
-keepattributes *Annotation*
