package ua.kherson.weather;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class MainActivity extends Activity {
    private LinearLayout root, content;
    private TextView status;
    private Button refresh;

    private static final String URL_STRING =
        "https://api.open-meteo.com/v1/forecast?latitude=46.6354&longitude=32.6169&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,surface_pressure&hourly=temperature_2m,precipitation_probability,weather_code,wind_speed_10m&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=Europe%2FKyiv&forecast_days=7";

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private TextView line(LinearLayout parent, String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setPadding(0, dp(6), 0, dp(6));
        parent.addView(t);
        return t;
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(0xff101923);
        getWindow().setNavigationBarColor(0xff101923);

        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(1);
        root.setPadding(dp(20), dp(16), dp(20), dp(24));
        root.setBackgroundColor(0xff101923);
        scroll.addView(root);
        setContentView(scroll);

        line(root, "Херсон", 32);
        status = line(root, "Загрузка…", 14);

        refresh = new Button(this);
        refresh.setText("Обновить прогноз");
        root.addView(refresh);

        content = new LinearLayout(this);
        content.setOrientation(1);
        root.addView(content);

        refresh.setOnClickListener(v -> load());

        String cached = getPreferences(0)
            .getString("forecast", "");

        if (!cached.isEmpty()) {
            try {
                render(new JSONObject(cached));
                status.setText("Сохранённый прогноз");
            } catch (Exception ignored) {}
        }

        load();
    }

    private void load() {
        refresh.setEnabled(false);
        status.setText("Обновление…");

        new Thread(() -> {
            HttpURLConnection c = null;

            try {
                c = (HttpURLConnection)
                    new URL(URL_STRING).openConnection();

                c.setConnectTimeout(15000);
                c.setReadTimeout(15000);

                if (c.getResponseCode() != 200)
                    throw new IOException("HTTP " + c.getResponseCode());

                StringBuilder sb = new StringBuilder();

                try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), "UTF-8"))) {

                    String l;
                    while ((l = r.readLine()) != null)
                        sb.append(l);
                }

                JSONObject data = new JSONObject(sb.toString());

                runOnUiThread(() -> {
                    try {
                        render(data);

                        getPreferences(0).edit()
                            .putString("forecast", data.toString())
                            .apply();

                        status.setText("Open-Meteo • " +
                            data.getJSONObject("current")
                            .getString("time").replace('T', ' '));

                    } catch (Exception e) {
                        status.setText("Ошибка данных: " + e.getMessage());
                    } finally {
                        refresh.setEnabled(true);
                    }
                });

            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("Нет обновления. Проверьте интернет.");
                    refresh.setEnabled(true);
                });

            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    private String temp(double x) {
        return Double.isNaN(x) ? "—" :
            String.format(Locale.ROOT, "%+.0f°", x);
    }

    private String weather(int c) {
        if (c == 0) return "Ясно";
        if (c <= 3) return "Облачно";
        if (c <= 48) return "Туман";
        if (c >= 95) return "Гроза";
        if ((c >= 71 && c <= 77) || c == 85 || c == 86)
            return "Снег";
        return "Осадки";
    }

    private void render(JSONObject data) throws JSONException {
        JSONObject c = data.getJSONObject("current");
        JSONObject h = data.getJSONObject("hourly");
        JSONObject d = data.getJSONObject("daily");

        JSONArray ht = h.getJSONArray("time");
        JSONArray dt = d.getJSONArray("time");

        content.removeAllViews();

        line(content, temp(c.optDouble("temperature_2m")), 58);

        line(content,
            weather(c.optInt("weather_code")) +
            " · ощущается " +
            temp(c.optDouble("apparent_temperature")), 19);

        line(content,
            "Ветер: " + c.optDouble("wind_speed_10m") +
            " км/ч · порывы " +
            c.optDouble("wind_gusts_10m") + " км/ч", 16);

        line(content,
            "Направление: " + c.optInt("wind_direction_10m") +
            "° · влажность " +
            c.optInt("relative_humidity_2m") + "%", 16);

        line(content,
            "Давление: " +
            Math.round(c.optDouble("surface_pressure") * 0.750062) +
            " мм рт. ст.", 16);

        line(content, "Следующие 48 часов", 23);

        String now = c.getString("time");
        int count = 0;

        for (int i = 0; i < ht.length() && count < 48; i++) {
            String t = ht.getString(i);
            if (t.compareTo(now) < 0) continue;

            line(content,
                t.substring(8, 10) + "." +
                t.substring(5, 7) + "  " +
                t.substring(11) + "    " +
                temp(h.getJSONArray("temperature_2m").optDouble(i)) +
                "    " +
                weather(h.getJSONArray("weather_code").optInt(i)) +
                " · " +
                h.getJSONArray("precipitation_probability").optInt(i) +
                "%", 15);

            count++;
        }

        line(content, "Прогноз на 7 дней", 23);

        for (int i = 0; i < Math.min(7, dt.length()); i++) {
            String day = LocalDate.parse(dt.getString(i))
                .format(DateTimeFormatter.ofPattern(
                    "EEE, dd.MM", new Locale("ru")));

            line(content,
                day + "    " +
                temp(d.getJSONArray("temperature_2m_min").optDouble(i)) +
                " / " +
                temp(d.getJSONArray("temperature_2m_max").optDouble(i)) +
                "    " +
                weather(d.getJSONArray("weather_code").optInt(i)) +
                " · " +
                d.getJSONArray("precipitation_probability_max").optInt(i) +
                "%", 16);
        }
    }
}
