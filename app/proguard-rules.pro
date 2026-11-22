# Règles R8 de la version release (s'ajoutent à celles fournies par les bibliothèques).

# Widget (Glance) → WorkManager 2.7 → Room 2.2 : leurs règles (« -keep class * extends … » sans membres) gardent le nom
# des classes, mais pas les constructeurs appelés par réflexion ; R8 en mode complet les supprime. Sans ces lignes, la
# release plantait au démarrage : « Failed to create an instance of androidx.work.impl.WorkDatabase ».
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }
-keep class * extends androidx.work.Worker { <init>(android.content.Context, androidx.work.WorkerParameters); }
