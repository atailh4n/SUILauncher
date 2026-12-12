# No application code is obfuscated in a way that requires custom rules yet.
# The ad SDK, when present, ships its own consumer rules.

# The ads SDK pulls in WorkManager, which uses Room for its database. The old
# Room version resolved transitively ships only "-keep class *
# extends androidx.room.RoomDatabase", so R8 removes the generated
# WorkDatabase_Impl no-arg constructor that Room instantiates reflectively.
# Release ads builds then crash in androidx.startup.InitializationProvider with
# "Failed to create an instance of androidx.work.impl.WorkDatabase".
# Newer Room versions ship this rule themselves.
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
