package ua.kherson.weather;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.*;
import android.view.ViewGroup;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.Locale;

public class MainActivity extends Activity {

    private LinearLayout content;
    private Button refresh;

    private final String API =
        "https://api.open-meteo.com/v1/forecast"
        + "?latitude=46.6354&longitude=32.6169"
        + "&current=temperature_2m,relative_humidity_2m,"
        + "apparent_temperature,weather_code,surface_pressure,"
        + "wind_speed_10m,wind_direction_10m,wind_gusts_10m"
        + "&hourly=temperature_2m,apparent_temperature,"
        + "weather_code,precipitation_probability,"
        + "wind_speed_10m,surface_pressure"
        + "&daily=weather_code,temperature_2m_max,"
        + "temperature_2m_min,precipitation_probability_max,"
        + "wind_speed_10m_max,wind_gusts_10m_max"
        + "&wind_speed_unit=ms"
        + "&timezone=Europe%2FKyiv"
        + "&forecast_days=7";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(16, 25, 35));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(24), dp(18), dp(24));

        scroll.addView(content);
        setContentView(scroll);

        loadWeather();
    }

    private int dp(int value) {
        return (int)(value *
            getResources().getDisplayMetrics().density + 0.5f);
    }

    private void line(String text, int size, int color,
                      boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(5), 0, dp(5));

        if (bold) {
            view.setTypeface(null, Typeface.BOLD);
        }

        content.addView(view);
    }

    private void line(String text, int size) {
        line(text, size, Color.WHITE, false);
    }

    private void divider() {
        android.view.View v = new android.view.View(this);
        v.setBackgroundColor(Color.rgb(65, 80, 95));

        LinearLayout.LayoutParams p =
            new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));

        p.setMargins(0, dp(12), 0, dp(12));
        content.addView(v, p);
    }

    private void header() {
        content.removeAllViews();

        line("Херсон", 32, Color.WHITE, true);
        line("Прогноз погоды на 7 дней", 15,
             Color.rgb(160, 180, 200), false);

        refresh = new Button(this);
        refresh.setText("Обновить прогноз");
        refresh.setAllCaps(false);
        refresh.setOnClickListener(v -> loadWeather());
        content.addView(refresh);
    }

    private void loadWeather() {
        header();
        refresh.setEnabled(false);
        line("Загрузка прогноза...", 18);

        new Thread(() -> {
            HttpURLConnection connection = null;

            try {
                connection = (HttpURLConnection)
                    new URL(API).openConnection();

                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);

                if (connection.getResponseCode() != 200) {
                    throw new IOException(
                        "HTTP " + connection.getResponseCode());
                }

                StringBuilder result = new StringBuilder();

                try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                        connection.getInputStream(), "UTF-8"))) {

                    String s;

                    while ((s = reader.readLine()) != null) {
                        result.append(s);
                    }
                }

                JSONObject data = new JSONObject(result.toString());

                runOnUiThread(() -> showWeather(data));

            } catch (Exception e) {
                runOnUiThread(() -> {
                    header();
                    line("Не удалось загрузить погоду", 20);
                    line("Проверьте подключение к интернету.", 16);
                    line(e.getMessage(), 12);
                });
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }).start();
    }

    private String temperature(double value) {
        if (Double.isNaN(value)) return "—";

        return String.format(Locale.ROOT,
            "%+.0f°", value);
    }

    private String number(double value) {
        if (Double.isNaN(value)) return "—";

        return String.format(Locale.ROOT,
            "%.1f", value);
    }

    private String pressure(double value) {
        if (Double.isNaN(value)) return "—";

        return Math.round(value) + " гПа";
    }

    private String direction(double degrees) {
        if (Double.isNaN(degrees)) return "—";

        String[] names = {
            "С", "СВ", "В", "ЮВ",
            "Ю", "ЮЗ", "З", "СЗ"
        };

        int index = (int)Math.round(degrees / 45.0);
        return names[(index % 8 + 8) % 8];
    }

    private String weather(int code) {

        switch (code) {
            case 0: return "☀ Ясно";
            case 1: return "🌤 Малооблачно";
            case 2: return "⛅ Переменная облачность";
            case 3: return "☁ Пасмурно";
            case 45:
            case 48: return "🌫 Туман";
            case 51:
            case 53:
            case 55: return "🌦 Морось";
            case 56:
            case 57: return "🌧 Ледяная морось";
            case 61:
            case 63:
            case 65: return "🌧 Дождь";
            case 66:
            case 67: return "🌧 Ледяной дождь";
            case 71:
            case 73:
            case 75:
            case 77: return "❄ Снег";
            case 80:
            case 81:
            case 82: return "🌧 Ливень";
            case 85:
            case 86: return "❄ Снегопад";
            case 95:
            case 96:
            case 99: return "⛈ Гроза";
            default: return "Нет данных";
        }
    }

    private void showWeather(JSONObject data) {
        header();

        try {
            JSONObject c = data.getJSONObject("current");

            line(temperature(
                c.optDouble("temperature_2m")),
                64, Color.WHITE, true);

            line(weather(c.optInt("weather_code", -1)), 22);

            line("Ощущается: " + temperature(
                c.optDouble("apparent_temperature")), 18);

            divider();

            line("Ветер: " + number(
                c.optDouble("wind_speed_10m")) + " м/с", 18);

            line("Порывы: " + number(
                c.optDouble("wind_gusts_10m")) + " м/с", 18);

            line("Направление: " + direction(
                c.optDouble("wind_direction_10m")), 16);

            line("Влажность: " + number(
                c.optDouble("relative_humidity_2m")) + "%", 16);

            line("Давление: " + pressure(
                c.optDouble("surface_pressure")), 18);

            line("Обновлено: " +
                c.optString("time").replace("T", " "), 13,
                Color.rgb(155, 175, 195), false);

            divider();

            line("Почасовой прогноз — 48 часов",
                22, Color.WHITE, true);

            JSONObject h = data.getJSONObject("hourly");

            JSONArray ht = h.getJSONArray("time");
            JSONArray hp = h.getJSONArray("temperature_2m");
            JSONArray ha = h.getJSONArray("apparent_temperature");
            JSONArray hw = h.getJSONArray("wind_speed_10m");
            JSONArray hc = h.getJSONArray("weather_code");
            JSONArray hr = h.getJSONArray(
                "precipitation_probability");
            JSONArray hs = h.getJSONArray("surface_pressure");

            String now = c.optString("time");
            int start = 0;

            while (start < ht.length() &&
                ht.optString(start).compareTo(now) < 0) {
                start++;
            }

            for (int i = start;
                 i < Math.min(start + 48, ht.length()); i++) {

                String time = ht.optString(i).replace("T", " ");

                line(time + "    " +
                    temperature(hp.optDouble(i)), 19,
                    Color.rgb(105, 195, 255), true);

                line(weather(hc.optInt(i, -1)), 16);

                line("Ощущается: " +
                    temperature(ha.optDouble(i)) +
                    "  |  Ветер: " +
                    number(hw.optDouble(i)) + " м/с", 15);

                line("Осадки: " + hr.optString(i, "—") +
                    "%  |  " + pressure(hs.optDouble(i)), 15);

                divider();
            }

            line("Прогноз на 7 дней",
                24, Color.WHITE, true);

            JSONObject d = data.getJSONObject("daily");

            JSONArray dt = d.getJSONArray("time");
            JSONArray max = d.getJSONArray("temperature_2m_max");
            JSONArray min = d.getJSONArray("temperature_2m_min");
            JSONArray dc = d.getJSONArray("weather_code");
            JSONArray dw = d.getJSONArray("wind_speed_10m_max");
            JSONArray dg = d.getJSONArray("wind_gusts_10m_max");
            JSONArray dr = d.getJSONArray(
                "precipitation_probability_max");

            for (int i = 0;
                 i < Math.min(7, dt.length()); i++) {

                line(dt.optString(i), 20,
                    Color.rgb(105, 195, 255), true);

                line(weather(dc.optInt(i, -1)), 17);

                line("День: " +
                    temperature(max.optDouble(i)) +
                    "   Ночь: " +
                    temperature(min.optDouble(i)), 18);

                line("Ветер до " +
                    number(dw.optDouble(i)) + " м/с", 16);

                line("Порывы до " +
                    number(dg.optDouble(i)) + " м/с", 16);

                line("Вероятность осадков: " +
                    dr.optString(i, "—") + "%", 15);

                divider();
            }

            line("Источник: Open-Meteo", 13,
                Color.rgb(155, 175, 195), false);

        } catch (Exception e) {
            line("Ошибка обработки прогноза", 18);
            line(e.getMessage(), 13);
        }
    }
}
