package petent

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class Aplikacja : Application() {
    val dane by lazy { Dane(this) }
    val schowek by lazy { Schowek(filesDir, cacheDir) }
    val polozenia by lazy { Polozenia(java.io.File(filesDir, "adresy.json")) }
    override fun onCreate() {
        super.onCreate()
        schowek.usunGotowe()   // gotowe PDF-y leżą niezaszyfrowane tylko do zamknięcia aplikacji
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(KANAL, "Zmiany w dokumentach", NotificationManager.IMPORTANCE_DEFAULT))
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("dane", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequest.Builder(Sprawdzanie::class.java, 12, TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
}

const val KANAL = "zmiany"

class Sprawdzanie(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result = try {
        val nowe = (applicationContext as Aplikacja).dane.aktualizuj(); if (nowe.isNotEmpty()) powiadom(applicationContext, nowe); Result.success()
    } catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.success() }
}

fun powiadom(ctx: Context, z: List<Zmiana>) {
    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val i = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("ekran", "powiadomienia").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val styl = NotificationCompat.InboxStyle().also { s -> z.take(6).forEach { s.addLine(it.tytul) } }
    ctx.getSystemService(NotificationManager::class.java).notify(1, NotificationCompat.Builder(ctx, KANAL).setSmallIcon(R.drawable.powiadomienie).setColor(0xFF1E3A8A.toInt())
        .setContentTitle(if (z.size == 1) z[0].tytul else "Zmiany w dokumentach: ${z.size}").setContentText(if (z.size == 1) z[0].tresc else z[0].tytul).setStyle(if (z.size == 1) NotificationCompat.BigTextStyle().bigText(z[0].tresc) else styl).setContentIntent(i).setAutoCancel(true).build())
}
