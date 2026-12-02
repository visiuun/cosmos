# No reflection-based serialization or dependency injection is used; R8 defaults are sufficient.
-dontwarn org.jetbrains.annotations.**

# Glance instantiates widget action callbacks reflectively; widgets are looked up by class.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep class dev.vis.cosmos.widget.** extends androidx.glance.appwidget.GlanceAppWidget
-keep class dev.vis.cosmos.widget.** extends androidx.glance.appwidget.GlanceAppWidgetReceiver

# WorkManager (used by Glance) creates its Room database reflectively.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
