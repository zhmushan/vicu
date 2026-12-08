package com.zhmushan.vicu.feature.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zhmushan.vicu.MainActivity
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.model.AlpacaActivityEventRecord
import com.zhmushan.vicu.core.model.AlpacaOrder
import com.zhmushan.vicu.core.model.AlpacaTradeUpdateEvent
import com.zhmushan.vicu.core.model.AppNotificationPreferences
import com.zhmushan.vicu.core.model.LiveActivitySettings
import com.zhmushan.vicu.core.model.NotificationDispatchEngine
import com.zhmushan.vicu.core.model.NotificationPayload
import com.zhmushan.vicu.core.model.NotificationPolicy
import com.zhmushan.vicu.core.model.NotificationPresentation
import com.zhmushan.vicu.core.model.NotificationPriority
import com.zhmushan.vicu.core.model.OngoingOrderNotificationAction
import com.zhmushan.vicu.core.model.OrderActivityPhase
import com.zhmushan.vicu.core.model.OrderOngoingContent
import com.zhmushan.vicu.core.model.VicuDeepLink

/**
 * Coordinates Android Ongoing Lock-Screen Order notifications and Trade / Account alert
 * notifications via [NotificationDispatchEngine]. Never throws when notifications or runtime
 * `POST_NOTIFICATIONS` permissions are denied.
 */
class AndroidOrderNotificationManager(
    private val context: Context,
    val engine: NotificationDispatchEngine = NotificationDispatchEngine(),
) {
    private val appContext = context.applicationContext
    private val managerCompat: NotificationManagerCompat by lazy {
        NotificationManagerCompat.from(appContext)
    }

    fun hasNotificationPermission(): Boolean {
        if (!managerCompat.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return true
    }

    fun ensureChannels() {
        val sysManager = appContext.getSystemService(NotificationManager::class.java) ?: return
        val ongoingChannel = NotificationChannel(
            CHANNEL_ORDER_ONGOING,
            appContext.getString(R.string.android_notifications_channel_ongoing_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = appContext.getString(R.string.android_notifications_channel_ongoing_desc)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val alertsChannel = NotificationChannel(
            CHANNEL_TRADE_ALERTS,
            appContext.getString(R.string.android_notifications_channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = appContext.getString(R.string.android_notifications_channel_alerts_desc)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        sysManager.createNotificationChannel(ongoingChannel)
        sysManager.createNotificationChannel(alertsChannel)
    }

    @SuppressLint("MissingPermission")
    fun reconcileOrders(
        orders: List<AlpacaOrder>,
        preferences: AppNotificationPreferences,
        liveSettings: LiveActivitySettings,
        isChinese: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (!liveSettings.isEnabled || !liveSettings.orderCardEnabled || !hasNotificationPermission()) {
            runCatching { managerCompat.cancel(ONGOING_NOTIFICATION_ID) }
            return
        }
        ensureChannels()

        when (val action = engine.reconcileOrders(orders, liveSettings, isChinese, nowMs)) {
            OngoingOrderNotificationAction.Clear -> {
                runCatching { managerCompat.cancel(ONGOING_NOTIFICATION_ID) }
            }
            is OngoingOrderNotificationAction.ShowOngoing -> {
                postOngoingCard(action.content, isOngoing = true, isChinese = isChinese)
            }
            is OngoingOrderNotificationAction.ShowTerminal -> {
                if (preferences.isEnabled && preferences.tradeOrderStatusNotificationsEnabled) {
                    postOngoingCard(action.content, isOngoing = false, isChinese = isChinese)
                } else {
                    runCatching { managerCompat.cancel(ONGOING_NOTIFICATION_ID) }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun onOrderSubmitted(
        order: AlpacaOrder,
        preferences: AppNotificationPreferences,
        isChinese: Boolean,
    ) {
        if (!hasNotificationPermission()) return
        val payload = engine.evaluateOrderSubmitted(order, preferences, isChinese) ?: return
        ensureChannels()
        postAlertPayload(payload)
    }

    @SuppressLint("MissingPermission")
    fun onTradeUpdate(
        event: AlpacaTradeUpdateEvent,
        preferences: AppNotificationPreferences,
        isChinese: Boolean,
    ) {
        if (!hasNotificationPermission()) return
        val payload = engine.evaluateTradeUpdate(event, preferences, isChinese) ?: return
        ensureChannels()
        postAlertPayload(payload)
    }

    @SuppressLint("MissingPermission")
    fun onAccountActivity(
        event: AlpacaActivityEventRecord,
        preferences: AppNotificationPreferences,
        isChinese: Boolean,
    ) {
        if (!hasNotificationPermission()) return
        if (!NotificationPolicy.shouldNotifyActivityEvent(event, preferences)) return
        ensureChannels()
        val payload = NotificationPresentation.accountActivity(event, isChinese)
        postAlertPayload(payload)
    }

    @SuppressLint("MissingPermission")
    fun postTestNotification(): Boolean {
        if (!hasNotificationPermission()) return false
        ensureChannels()
        val deepLink = VicuDeepLink.orderUri(orderId = TEST_ORDER_ID, symbol = "AAPL") ?: "vicu://order/$TEST_ORDER_ID"
        val notification = NotificationCompat.Builder(appContext, CHANNEL_TRADE_ALERTS)
            .setSmallIcon(R.drawable.ic_vicu_notification)
            .setContentTitle(appContext.getString(R.string.android_notifications_test_title))
            .setContentText(appContext.getString(R.string.android_notifications_test_body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(createOrderPendingIntent(deepLink, requestCode = 7701))
            .build()
        return runCatching {
            managerCompat.notify(TEST_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun clearAll() {
        engine.resetDedupeHistory()
        runCatching { managerCompat.cancelAll() }
    }

    @SuppressLint("MissingPermission")
    private fun postOngoingCard(
        content: OrderOngoingContent,
        isOngoing: Boolean,
        isChinese: Boolean,
    ) {
        val viewUri = VicuDeepLink.orderUri(orderId = content.orderId, symbol = content.symbol)
            ?: return
        val headerTitle = "${content.symbol} · ${content.sideLabel} ${content.orderTypeLabel}"
        val summaryLine = buildList {
            add(content.statusTitle)
            add(content.fillRatioText)
            if (content.detailLine.isNotBlank()) add(content.detailLine)
            content.additionalOrdersText?.let { add(it) }
        }.joinToString(" · ")

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ORDER_ONGOING)
            .setSmallIcon(R.drawable.ic_vicu_notification)
            .setContentTitle(headerTitle)
            .setContentText(summaryLine)
            .setSubText(content.asOfText)
            .setOngoing(isOngoing)
            .setAutoCancel(!isOngoing)
            .setOnlyAlertOnce(true)
            .setSilent(isOngoing)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(createOrderPendingIntent(viewUri, requestCode = ONGOING_NOTIFICATION_ID))

        if (content.phase == OrderActivityPhase.PARTIALLY_FILLED && content.progressPercentInt in 1..99) {
            builder.setProgress(100, content.progressPercentInt, false)
        } else {
            builder.setProgress(0, 0, false)
        }

        val viewLabel = if (isChinese) "查看订单" else "View order"
        builder.addAction(
            0,
            viewLabel,
            createOrderPendingIntent(viewUri, requestCode = ONGOING_NOTIFICATION_ID + 1),
        )

        val cancelTitle = content.cancelActionTitle
        if (isOngoing && content.allowsCancellation && cancelTitle != null) {
            val cancelUri = VicuDeepLink.orderUri(
                orderId = content.orderId,
                symbol = content.symbol,
                armsCancellation = true,
            )
            if (cancelUri != null) {
                builder.addAction(
                    0,
                    cancelTitle,
                    createOrderPendingIntent(cancelUri, requestCode = ONGOING_NOTIFICATION_ID + 2),
                )
            }
        }

        runCatching {
            managerCompat.notify(ONGOING_NOTIFICATION_ID, builder.build())
        }
    }

    @SuppressLint("MissingPermission")
    private fun postAlertPayload(payload: NotificationPayload) {
        val orderId = payload.userInfo["order_id"]?.takeIf { it.isNotBlank() }
        val symbol = payload.userInfo["symbol"]?.takeIf { it.isNotBlank() }
        val deepLinkUri = orderId?.let { VicuDeepLink.orderUri(it, symbol = symbol) }

        val combinedText = listOf(payload.subtitle, payload.body)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        val priority = when (payload.priority) {
            NotificationPriority.HIGH -> NotificationCompat.PRIORITY_HIGH
            NotificationPriority.NORMAL -> NotificationCompat.PRIORITY_DEFAULT
            NotificationPriority.LOW -> NotificationCompat.PRIORITY_LOW
        }

        val builder = NotificationCompat.Builder(appContext, CHANNEL_TRADE_ALERTS)
            .setSmallIcon(R.drawable.ic_vicu_notification)
            .setContentTitle(payload.title)
            .setContentText(combinedText.ifBlank { payload.title })
            .setStyle(NotificationCompat.BigTextStyle().bigText(combinedText.ifBlank { payload.title }))
            .setGroup(payload.threadIdentifier)
            .setPriority(priority)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)

        if (!payload.priority.playsSound) {
            builder.setSilent(true)
        }
        if (deepLinkUri != null) {
            builder.setContentIntent(
                createOrderPendingIntent(
                    deepLinkUri = deepLinkUri,
                    requestCode = payload.requestIdentifier.hashCode(),
                ),
            )
        }

        runCatching {
            val notifId = 20_000 + (payload.requestIdentifier.hashCode() and 0x7FFF)
            managerCompat.notify(notifId, builder.build())
        }
    }

    private fun createOrderPendingIntent(
        deepLinkUri: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLinkUri), appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_ORDER_ONGOING = "vicu_order_ongoing"
        const val CHANNEL_TRADE_ALERTS = "vicu_trade_alerts"
        private const val ONGOING_NOTIFICATION_ID = 10_001
        private const val TEST_NOTIFICATION_ID = 10_002
        private const val TEST_ORDER_ID = "demo-order-aapl-001"
    }
}
