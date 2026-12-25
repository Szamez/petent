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
        jezyk(Jezyk.zapisany(getSharedPreferences("petent", 0)))
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("dane", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequest.Builder(Sprawdzanie::class.java, 12, TimeUnit.HOURS).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build())
    }
    /** Ustawia język aplikacji i nazwę kanału powiadomień w ustawieniach telefonu. */
    fun jezyk(kod: String) { Jezyk.ustaw(dane, kod); getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(KANAL, t("Zmiany w dokumentach"), NotificationManager.IMPORTANCE_DEFAULT)) }
}

const val KANAL = "zmiany"

class Sprawdzanie(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result = try {
        // Druki z gov.pl telefon sprawdza niezależnie od tego, czy serwer z danymi odpowiada.
        val a = applicationContext as Aplikacja; var blad = false; val nowe = try { a.dane.aktualizuj() } catch (_: Exception) { blad = true; emptyList() } + a.dane.druki!!.sprawdz(a.dane)
        a.jezyk(Jezyk.teraz.kod); if (nowe.isNotEmpty()) powiadom(applicationContext, nowe); if (blad && runAttemptCount < 3) Result.retry() else Result.success()
    } catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.success() }
}

fun powiadom(ctx: Context, z: List<Zmiana>) {
    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val i = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).putExtra("ekran", "powiadomienia").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    // Zwinięte: jeden pasek z tytułem. Rozwinięte: cała treść zmian, bez otwierania aplikacji.
    val tytul = if (z.size == 1) t(z[0].tytul) else t("Zmiany w dokumentach: ${z.size}"); val krotko = if (z.size == 1) t(z[0].tresc) else z.joinToString(", ") { t(it.tytul) }
    fun calosc(x: Zmiana) = (listOf(t(x.tresc)) + x.lista.map { "• " + t(it) }).joinToString("\n")
    val cale = if (z.size == 1) calosc(z[0]) else z.joinToString("\n\n") { t(it.tytul) + "\n" + calosc(it) }
    ctx.getSystemService(NotificationManager::class.java).notify(1, NotificationCompat.Builder(ctx, KANAL).setSmallIcon(R.drawable.powiadomienie).setLargeIcon(ikona(ctx)).setColor(0xFF1E3A8A.toInt())
        .setContentTitle(tytul).setContentText(krotko).setStyle(NotificationCompat.BigTextStyle().setBigContentTitle(tytul).bigText(cale)).setContentIntent(i).setAutoCancel(true).build())
}

/** Kolorowa ikona aplikacji jako obrazek w powiadomieniu. */
private fun ikona(ctx: Context) = androidx.core.content.ContextCompat.getDrawable(ctx, R.mipmap.ikona)!!.let { d -> val b = android.graphics.Bitmap.createBitmap(192, 192, android.graphics.Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 192, 192); d.draw(android.graphics.Canvas(b)); b }
