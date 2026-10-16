package ru.yanus171.feedexfork.service;

import static ru.yanus171.feedexfork.MainApplication.MARKED_AS_STARRED_NOTIFICATION_CHANNEL_ID;
import static ru.yanus171.feedexfork.MainApplication.UNREAD_NOTIFICATION_CHANNEL_ID;
import static ru.yanus171.feedexfork.service.BroadcastActionReciever.Action;
import static ru.yanus171.feedexfork.view.StatusText.GetPendingIntentRequestCode;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;

import java.util.ArrayList;

import ru.yanus171.feedexfork.Constants;
import ru.yanus171.feedexfork.MainApplication;
import ru.yanus171.feedexfork.R;
import ru.yanus171.feedexfork.activity.HomeActivity;
import ru.yanus171.feedexfork.utils.PrefUtils;

/**
 * Уведомления FetcherService: «несколько статей помечены звёздочкой»,
 * «N новых статей», «отмена звёздочки».
 *
 * <p>Вынесено из {@link FetcherService} для декомпозиции. Логика не меняется.</p>
 */
public final class FetcherNotifications {

    private FetcherNotifications() {
    }

    /**
     * Большие тексты могут валить NotificationManager.notify() на некоторых
     * прошивках (например, EMUI 8: SecurityException в queueNotificationWithTag),
     * поэтому текст ограничен MAX_ITEMS + суффикс «... and N more».
     */
    private static final int NOTIFICATION_MAX_ITEMS = 5;
    private static final int NOTIFICATION_MAX_TEXT_LENGTH = 1024;

    public static String joinNotificationText(ArrayList<String> list) {
        String text = TextUtils.join(", ", list.subList(0, Math.min(list.size(), NOTIFICATION_MAX_ITEMS)));
        if (list.size() > NOTIFICATION_MAX_ITEMS)
            text += " " + MainApplication.getContext().getString(R.string.and_n_more, list.size() - NOTIFICATION_MAX_ITEMS);
        if (text.length() > NOTIFICATION_MAX_TEXT_LENGTH)
            text = text.substring(0, NOTIFICATION_MAX_TEXT_LENGTH) + "…";
        return text;
    }

    public static void showEventNotification(String text, int captionID, Intent intent, int ID, PendingIntent cancelPI) {
        if ( Build.VERSION.SDK_INT < 26 && !PrefUtils.getBoolean(PrefUtils.NOTIFICATIONS_ENABLED, true) )
            return;
        PendingIntent contentIntent = PendingIntent.getActivity(MainApplication.getContext(), 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(MainApplication.getContext())
                .setContentIntent(contentIntent)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setWhen(System.currentTimeMillis())
                .setAutoCancel(true)
                .setContentTitle(MainApplication.getContext().getString(captionID));
        if (Build.VERSION.SDK_INT >= 26 ) {
            if (ID == Constants.NOTIFICATION_ID_NEW_ITEMS_COUNT)
                builder.setChannelId(UNREAD_NOTIFICATION_CHANNEL_ID);
            else if ( ID == Constants.NOTIFICATION_ID_MANY_ITEMS_MARKED_STARRED )
                builder.setChannelId(MARKED_AS_STARRED_NOTIFICATION_CHANNEL_ID);
            else
                builder.setChannelId(UNREAD_NOTIFICATION_CHANNEL_ID);
            if ( cancelPI != null )
                builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, MainApplication.getContext().getString(android.R.string.cancel), cancelPI);
        } else {
            if (PrefUtils.getBoolean(PrefUtils.NOTIFICATIONS_VIBRATE, false))
                builder.setVibrate(new long[]{0, 1000});
            String ringtone = PrefUtils.getString(PrefUtils.NOTIFICATIONS_RINGTONE, null);
            if (ringtone != null && ringtone.length() > 0)
                builder.setSound(Uri.parse(ringtone));
            if (PrefUtils.getBoolean(PrefUtils.NOTIFICATIONS_LIGHT, false))
                builder.setLights(0xffffffff, 300, 1000);
        }
        Notification nf;
        if (Build.VERSION.SDK_INT < 16)
            nf = builder.setContentText(text).build();
        else
            nf = new NotificationCompat.BigTextStyle(builder.setContentText(text)).bigText(text).build();

        if (Constants.NOTIF_MGR != null)
            Constants.NOTIF_MGR.notify(ID, nf);
    }

    public static PendingIntent createCancelStarPI(String link, int notificationID) {
        Intent intent = new Intent(MainApplication.getContext(), BroadcastActionReciever.class);
        intent.setAction( Action );
        intent.putExtra("UnstarArticle", true );
        intent.putExtra(android.content.Intent.EXTRA_TEXT, link );
        intent.putExtra(Constants.EXTRA_ID, notificationID );
        return PendingIntent.getBroadcast(MainApplication.getContext(), GetPendingIntentRequestCode(), intent, PendingIntent.FLAG_IMMUTABLE);
    }

    public static void cancelStarNotification(long entryID) {
        if ( Constants.NOTIF_MGR != null ) {
            Constants.NOTIF_MGR.cancel((int) entryID);
            Constants.NOTIF_MGR.cancel(Constants.NOTIFICATION_ID_MANY_ITEMS_MARKED_STARRED);
            Constants.NOTIF_MGR.cancel(Constants.NOTIFICATION_ID_NEW_ITEMS_COUNT);
        }
    }
}
