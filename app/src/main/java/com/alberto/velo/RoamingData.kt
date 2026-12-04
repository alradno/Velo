package com.alberto.velo

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.telephony.SubscriptionManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.work.*
import java.net.Inet4Address
import java.util.concurrent.TimeUnit

/**
 * Mobile data in roaming can connect with only an IPv6 address and no NAT64, which leaves every
 * IPv4-only destination unreachable. On the OPPO this happens whenever a system update resets the
 * carrier APN's roaming protocol to IPv4/IPv6. Android reserves APN writes for system and carrier
 * apps, so Velo only detects the symptom and takes the user to the APN editor.
 */
data class CellularLink(val roaming: Boolean, val hasIpv4: Boolean, val hasNat64: Boolean) {
    val stranded get() = roaming && !hasIpv4 && !hasNat64
}
data class RoamingAlert(val active: Boolean = false, val notifiedAt: Long = 0)
data class RoamingStep(val alert: RoamingAlert, val notify: Boolean = false, val clear: Boolean = false)

object RoamingPolicy {
    const val REPEAT_MS = 24 * 3_600_000L
    fun stranded(links: List<CellularLink>) = links.any { it.stranded }
    /** One notification per episode, repeated daily while it lasts; cleared only when healthy mobile data is seen. */
    fun step(links: List<CellularLink>, alert: RoamingAlert, now: Long): RoamingStep = when {
        stranded(links) -> if (!alert.active || now - alert.notifiedAt >= REPEAT_MS || now < alert.notifiedAt) RoamingStep(RoamingAlert(true, now), notify = true) else RoamingStep(alert)
        links.isEmpty() -> RoamingStep(alert)
        else -> RoamingStep(RoamingAlert(), clear = alert.active)
    }
    fun status(links: List<CellularLink>) = when {
        links.isEmpty() -> "Ahora no hay datos móviles activos que comprobar."
        stranded(links) -> "Ahora: en itinerancia sin IPv4. Hay que corregir la APN."
        links.any { it.roaming } -> "Ahora: en itinerancia y con salida a IPv4. Correcto."
        else -> "Ahora: en tu red, sin itinerancia. Correcto."
    }
}

object RoamingWatch {
    const val CHANNEL = "velo-roaming"
    private const val NOTIFICATION = 7301
    private const val CHECK = "velo-roaming-check"
    private const val PERIODIC = "velo-roaming-periodic"
    private const val PREFS = "velo-roaming"
    private const val APN_ITEM_TYPE = "vnd.android.cursor.item/telephony-carrier"

    /** Brings the background work in line with the setting and queues a check. No service stays running. */
    fun apply(context: Context, enabled: Boolean, checkInSeconds: Long = 0) {
        val app = context.applicationContext; val work = WorkManager.getInstance(app)
        if (!enabled) {
            work.cancelUniqueWork(CHECK); work.cancelUniqueWork(PERIODIC); disarm(app)
            app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
            return
        }
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<RoamingWorker>(3, TimeUnit.HOURS).build())
        work.enqueueUniqueWork(CHECK, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RoamingWorker>().setInitialDelay(checkInSeconds, TimeUnit.SECONDS).build())
    }

    /** Mobile-data networks with Internet; the VPN on top and IMS-only networks are not what gets stranded. */
    @Suppress("DEPRECATION")
    fun links(context: Context): List<CellularLink> {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return emptyList()
        return runCatching { manager.allNetworks.mapNotNull { network ->
            val caps = manager.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) return@mapNotNull null
            val link = manager.getLinkProperties(network) ?: return@mapNotNull null
            CellularLink(!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING), link.linkAddresses.any { it.address is Inet4Address }, Build.VERSION.SDK_INT >= 30 && link.nat64Prefix != null)
        } }.getOrDefault(emptyList())
    }

    fun check(context: Context) {
        val app = context.applicationContext
        if (!Store(app).load().settings.roamingWatch) return
        val links = links(app); val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val before = RoamingAlert(prefs.getBoolean("active", false), prefs.getLong("notifiedAt", 0))
        val step = RoamingPolicy.step(links, before, System.currentTimeMillis())
        // A notification Android would not show does not count as given.
        val alert = if (step.notify && !notify(app)) before else step.alert
        if (step.clear) app.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
        prefs.edit().putBoolean("active", alert.active).putLong("notifiedAt", alert.notifiedAt).apply()
        // Android delivers this callback once and drops it, so it is only armed while there is no
        // mobile data: armed with a network already up, it would fire again at once, in a loop.
        if (links.isEmpty()) arm(app)
    }

    private fun callback(context: Context) = PendingIntent.getBroadcast(context, 3, Intent(context, RoamingNetworkReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun arm(context: Context) { runCatching { context.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), callback(context)) } }
    private fun disarm(context: Context) { runCatching { context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback(context)) } }

    private fun notify(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 33 && !context.hasPermission(Manifest.permission.POST_NOTIFICATIONS) || !manager.areNotificationsEnabled()) return false
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Datos en itinerancia", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 2, Intent(context, ApnActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = "Los datos móviles están conectados en itinerancia sin IPv4. Toca para abrir la APN, pon el protocolo de itinerancia (roaming) en IPv4 y guarda."
        manager.notify(NOTIFICATION, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_velo).setContentTitle("Datos móviles sin IPv4").setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
        return true
    }

    /** Android only tells system and carrier apps which APN is in use; elsewhere this is null. */
    private fun preferredApnId(context: Context, subscription: Int): Long? = runCatching {
        val path = if (SubscriptionManager.isValidSubscriptionId(subscription)) "preferapn/subId/$subscription" else "preferapn"
        context.contentResolver.query(Uri.parse("content://telephony/carriers/$path"), arrayOf("_id"), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
    }.getOrNull()

    /** Opens the editor of the APN in use when its id can be read, else the APN list of the data SIM, else the closest network screen. */
    fun openApn(context: Context): Boolean {
        val subscription = SubscriptionManager.getDefaultDataSubscriptionId()
        val editor = preferredApnId(context, subscription)?.let { Intent(Intent.ACTION_EDIT).setDataAndType(Uri.parse("content://telephony/carriers/$it"), APN_ITEM_TYPE) }
        return listOfNotNull(editor, Intent(AndroidSettings.ACTION_APN_SETTINGS), Intent(AndroidSettings.ACTION_NETWORK_OPERATOR_SETTINGS), Intent(AndroidSettings.ACTION_WIRELESS_SETTINGS)).any { intent ->
            if (SubscriptionManager.isValidSubscriptionId(subscription)) intent.putExtra("sub_id", subscription).putExtra(AndroidSettings.EXTRA_SUB_ID, subscription)
            runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
    }
}

class RoamingWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result { runCatching { RoamingWatch.check(applicationContext) }.onFailure { android.util.Log.e("Velo", "No se pudieron comprobar los datos en itinerancia", it) }; return Result.success() }
}

/** A system update always reboots, and that is when the APN gets reset: check shortly after boot. */
class RoamingBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runCatching { RoamingWatch.apply(context, Store(context).load().settings.roamingWatch, 90) }
    }
}

/** Mobile data has just come up; give Android a moment to finish addresses and NAT64 discovery. */
class RoamingNetworkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { runCatching { RoamingWatch.apply(context, Store(context).load().settings.roamingWatch, 25) } }
}

/** No screen of its own: target of the notification, it forwards to the APN settings and leaves. */
class ApnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!RoamingWatch.openApn(this)) Toast.makeText(this, "No se pudo abrir la APN. Búscala en los ajustes de red móvil.", Toast.LENGTH_LONG).show()
        finish()
    }
}
