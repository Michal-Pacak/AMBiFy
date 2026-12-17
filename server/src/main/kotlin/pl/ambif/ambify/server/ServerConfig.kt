package pl.ambif.ambify.server

// Settings come from environment variables (set in the systemd unit on the home server).
data class ServerConfig(
    val host: String,
    val port: Int,
    val databasePath: String,
    val nasPath: String,
    val backupDir: String,
    /** Where publish-app.sh puts the app for download; outside the program directory that deploy.sh replaces. */
    val releasesDir: String,
    /** Pliki logu zdarzeń telefonów dzieci (build kids); poza katalogiem programu, deploy.sh ich nie nadpisuje. */
    val monitorDir: String,
    /** False on the TEST server: its test data has no daily copy, so the backup check would always warn. */
    val backupCheck: Boolean = true,
    /** 0.7.11: the Firebase service account key (sends push); null = no push (the phones ask by themselves). */
    val fcmKeyPath: String? = null,
    /** 0.8.1: report statuses from the bug register, written by server/deploy/register-sync.py (deploy.sh keeps it). */
    val registerPath: String = "/opt/ambify-server/register/report-status.json",
    /** 0.8.3: the Google OAuth client (client_secret JSON, "web"); null = Kalendarz Google off on this server. */
    val googleOauthPath: String? = null,
    /** Where Google comes back after signing in (must be on the client's list in Google Cloud Console). */
    val googleRedirect: String = "https://ambify.pacak.waw.pl/google/callback",
    /** The app's address scheme for coming back from the browser: "ambify", the TEST app "ambifytest". */
    val googleReturnScheme: String = "ambify",
) {
    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()) = ServerConfig(
            host = env["AMBIFY_HOST"] ?: "127.0.0.1",
            port = env["AMBIFY_PORT"]?.toInt() ?: 8080,
            databasePath = env["AMBIFY_DB"] ?: "data/ambify.db",
            nasPath = env["AMBIFY_NAS"] ?: "/mnt/nas",
            backupDir = env["AMBIFY_BACKUP_DIR"] ?: "/mnt/nas/Backup/serverek/ambify",
            releasesDir = env["AMBIFY_RELEASES"] ?: "/opt/ambify-server/releases",
            monitorDir = env["AMBIFY_MONITOR"] ?: "/opt/ambify-server/monitor",
            backupCheck = env["AMBIFY_BACKUP_CHECK"] != "0",
            fcmKeyPath = env["AMBIFY_FCM_KEY"]?.takeIf { it.isNotBlank() },
            registerPath = env["AMBIFY_REGISTER"] ?: "/opt/ambify-server/register/report-status.json",
            googleOauthPath = env["AMBIFY_GOOGLE_OAUTH"]?.takeIf { it.isNotBlank() },
            googleRedirect = env["AMBIFY_GOOGLE_REDIRECT"] ?: "https://ambify.pacak.waw.pl/google/callback",
            googleReturnScheme = env["AMBIFY_GOOGLE_RETURN"] ?: "ambify",
        )
    }
}
