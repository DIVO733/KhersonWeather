package ua.kherson.weather;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
import org.json.JSONObject;

public class WeatherWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context,
                         AppWidgetManager manager,
                         int[] ids) {

        MainActivity.schedule(context);
        updateAll(context);
    }

    static void updateAll(Context context) {

        AppWidgetManager manager =
            AppWidgetManager.getInstance(context);

        int[] ids = manager.getAppWidgetIds(
            new ComponentName(context, WeatherWidget.class));

        for (int id : ids) {

            RemoteViews views = new RemoteViews(
                context.getPackageName(),
                R.layout.weather_widget);

            Intent intent = new Intent(
                context, MainActivity.class);

            PendingIntent pending =
                PendingIntent.getActivity(
                    context, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT |
                    PendingIntent.FLAG_IMMUTABLE);

            views.setOnClickPendingIntent(
                R.id.widget_root, pending);

            try {

                String raw = MainActivity.cache(context)
                    .getString("data", "");

                JSONObject c = new JSONObject(raw)
                    .getJSONObject("current");

                int code = c.optInt("weather_code", -1);

                views.setTextViewText(R.id.widget_temp,
                    MainActivity.icon(code,
                        c.optInt("is_day", 1) == 1)
                    + " " +
                    MainActivity.temp(
                        c.optDouble("temperature_2m")));

                views.setTextViewText(R.id.widget_feels,
                    "Ощущается " +
                    MainActivity.temp(
                        c.optDouble("apparent_temperature")));

                views.setTextViewText(R.id.widget_wind,
                    "Ветер " +
                    MainActivity.dir(
                        c.optDouble("wind_direction_10m"))
                    + " " +
                    MainActivity.num(
                        c.optDouble("wind_speed_10m"))
                    + " м/с");

                views.setTextViewText(R.id.widget_pressure,
                    MainActivity.integer(
                        c.optDouble("surface_pressure"))
                    + " гПа");

                long updated = MainActivity.cache(context)
                    .getLong("updated", 0);

                views.setTextViewText(R.id.widget_updated,
                    "↻ " + MainActivity.date(updated,
                        "dd.MM HH:mm"));

            } catch (Exception e) {

                views.setTextViewText(
                    R.id.widget_temp, "—°");

                views.setTextViewText(
                    R.id.widget_updated,
                    "Откройте приложение");
            }

            manager.updateAppWidget(id, views);
        }
    }
}
