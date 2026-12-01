package ua.kherson.weather;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {

    static final int BG = 0xff101923;
    static final int PANEL = 0xff1c2b3a;
    static final int BLUE = 0xff82caff;
    static final int MUTED = 0xffaabed0;

    static final String API =
        "https://api.open-meteo.com/v1/forecast"
        + "?latitude=46.6354&longitude=32.6169"
        + "&current=temperature_2m,apparent_temperature,"
        + "relative_humidity_2m,weather_code,is_day,"
        + "wind_speed_10m,wind_direction_10m,"
        + "wind_gusts_10m,surface_pressure"
        + "&hourly=temperature_2m,apparent_temperature,"
        + "weather_code,is_day,precipitation_probability,"
        + "wind_speed_10m,wind_direction_10m,"
        + "wind_gusts_10m,surface_pressure"
        + "&daily=weather_code,temperature_2m_max,"
        + "temperature_2m_min,precipitation_probability_max,"
        + "wind_speed_10m_max,wind_gusts_10m_max,"
        + "wind_direction_10m_dominant"
        + "&wind_speed_unit=ms"
        + "&timezone=Europe%2FKyiv"
        + "&forecast_days=7";

    LinearLayout root, content;
    TextView status;
    Button refresh;
    boolean loading = false;

    boolean[] expanded = {true, false, false};

    Handler handler = new Handler(Looper.getMainLooper());

    Runnable timer = new Runnable() {
        public void run() {
            load();
            handler.postDelayed(this, 21600000L);
        }
    };

    SharedPreferences prefs;

    SharedPreferences.OnSharedPreferenceChangeListener listener =
        (p, key) -> {
            if ("updated".equals(key))
                runOnUiThread(() -> showCache());
        };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        prefs = cache(this);

        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);

        root = new LinearLayout(this);
        root.setOrientation(1);
        root.setPadding(dp(14), dp(16), dp(14), dp(24));

        scroll.addView(root);
        setContentView(scroll);

        text(root, "Херсон", 32, Color.WHITE, true);

        status = text(root, "Загрузка прогноза...",
            13, MUTED, false);

        refresh = new Button(this);
        refresh.setText("↻ Обновить прогноз");
        refresh.setAllCaps(false);
        refresh.setTextColor(Color.WHITE);
        refresh.setBackground(shape(PANEL, 12));
        refresh.setOnClickListener(v -> load());
        root.addView(refresh);

        content = new LinearLayout(this);
        content.setOrientation(1);
        root.addView(content);

        schedule(this);
        showCache();
    }

    @Override
    protected void onResume() {
        super.onResume();
        prefs.registerOnSharedPreferenceChangeListener(listener);
        showCache();
        handler.removeCallbacks(timer);
        handler.post(timer);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(timer);
        prefs.unregisterOnSharedPreferenceChangeListener(listener);
        super.onPause();
    }

    static SharedPreferences cache(Context c) {
        return c.getSharedPreferences(
            "weather_cache", Context.MODE_PRIVATE);
    }

    static void schedule(Context c) {
        JobScheduler js = (JobScheduler)
            c.getSystemService(Context.JOB_SCHEDULER_SERVICE);

        if (js == null) return;

        for (JobInfo j : js.getAllPendingJobs())
            if (j.getId() == 120) return;

        JobInfo job = new JobInfo.Builder(
            120, new ComponentName(c, WeatherJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(21600000L)
            .setPersisted(true)
            .build();

        js.schedule(job);
    }

    static JSONObject fetch() throws Exception {

        HttpURLConnection conn = (HttpURLConnection)
            new URL(API).openConnection();

        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);

        try {
            if (conn.getResponseCode() != 200)
                throw new IOException("HTTP error");

            StringBuilder sb = new StringBuilder();

            try (BufferedReader r = new BufferedReader(
                new InputStreamReader(
                    conn.getInputStream(), "UTF-8"))) {

                String line;
                while ((line = r.readLine()) != null)
                    sb.append(line);
            }

            JSONObject data = new JSONObject(sb.toString());

            data.getJSONObject("current");
            data.getJSONObject("hourly");
            data.getJSONObject("daily");

            return data;

        } finally {
            conn.disconnect();
        }
    }

    static void save(Context c, JSONObject data) {

        cache(c).edit()
            .putString("data", data.toString())
            .putLong("updated", System.currentTimeMillis())
            .apply();

        WeatherWidget.updateAll(c);
    }

    public static class WeatherJob extends JobService {

        volatile boolean stopped;

        @Override
        public boolean onStartJob(JobParameters params) {

            stopped = false;

            new Thread(() -> {
                boolean retry = false;

                try {
                    JSONObject data = fetch();
                    if (!stopped) save(this, data);
                } catch (Exception e) {
                    retry = true;
                }

                if (!stopped)
                    jobFinished(params, retry);

            }).start();

            return true;
        }

        @Override
        public boolean onStopJob(JobParameters params) {
            stopped = true;
            return true;
        }
    }

    void load() {

        if (loading) return;

        loading = true;
        refresh.setEnabled(false);
        status.setText("Обновление...");

        new Thread(() -> {

            try {
                save(this, fetch());

                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    loading = false;
                    refresh.setEnabled(true);
                    showCache();
                });

            } catch (Exception e) {

                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    loading = false;
                    refresh.setEnabled(true);
                    showCache();

                    status.setText(
                        prefs.contains("data")
                        ? status.getText() + " · Нет обновления"
                        : "Нет интернета. Повторите позже.");
                });
            }

        }).start();
    }

    static String date(long time, String pattern) {

        SimpleDateFormat f = new SimpleDateFormat(
            pattern, new Locale("ru"));

        f.setTimeZone(TimeZone.getTimeZone("Europe/Kyiv"));

        return f.format(new Date(time));
    }

    static String temp(double n) {
        if (Double.isNaN(n)) return "—";
        return String.format(Locale.ROOT, "%+.0f°", n);
    }

    static String num(double n) {
        if (Double.isNaN(n)) return "—";
        return String.format(Locale.ROOT, "%.1f", n);
    }

    static String integer(double n) {
        if (Double.isNaN(n)) return "—";
        return String.valueOf(Math.round(n));
    }

    static String dir(double n) {

        if (Double.isNaN(n)) return "—";

        String[] dirs = {
            "С", "СВ", "В", "ЮВ",
            "Ю", "ЮЗ", "З", "СЗ"
        };

        int i = (int)Math.round(n / 45.0);

        return dirs[(i % 8 + 8) % 8];
    }

    static String icon(int c, boolean day) {

        if (c == 0) return day ? "☀️" : "🌙";
        if (c == 1 || c == 2)
            return day ? "🌤️" : "☁️";

        if (c == 3) return "☁️";
        if (c == 45 || c == 48) return "🌫️";
        if (c >= 95) return "⛈️";

        if ((c >= 71 && c <= 77)
            || c == 85 || c == 86) return "❄️";

        if (c >= 51) return "🌧️";

        return "—";
    }

    static String weather(int c) {

        switch (c) {
            case 0: return "Ясно";
            case 1: return "Малооблачно";
            case 2: return "Переменная облачность";
            case 3: return "Пасмурно";
            case 45:
            case 48: return "Туман";
            case 51:
            case 53:
            case 55: return "Морось";
            case 56:
            case 57: return "Ледяная морось";
            case 61:
            case 63:
            case 65: return "Дождь";
            case 66:
            case 67: return "Ледяной дождь";
            case 71:
            case 73:
            case 75:
            case 77: return "Снег";
            case 80:
            case 81:
            case 82: return "Ливень";
            case 85:
            case 86: return "Снегопад";
            case 95:
            case 96:
            case 99: return "Гроза";
            default: return "Нет данных";
        }
    }

    static double val(JSONObject o, String key, int i) {
        JSONArray a = o.optJSONArray(key);
        return a == null ? Double.NaN : a.optDouble(i);
    }

    int dp(int n) {
        return Math.round(n *
            getResources().getDisplayMetrics().density);
    }

    GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    TextView text(LinearLayout parent, String value,
                  int size, int color, boolean bold) {

        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(3), 0, dp(3));

        if (bold)
            t.setTypeface(null, Typeface.BOLD);

        parent.addView(t);
        return t;
    }

    LinearLayout card(LinearLayout parent) {

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(1);
        box.setBackground(shape(PANEL, 14));
        box.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout.LayoutParams p =
            new LinearLayout.LayoutParams(-1, -2);

        p.setMargins(0, dp(10), 0, 0);

        parent.addView(box, p);
        return box;
    }

    void divider(LinearLayout parent) {

        View v = new View(this);
        v.setBackgroundColor(0xff344658);

        LinearLayout.LayoutParams p =
            new LinearLayout.LayoutParams(-1, dp(1));

        p.setMargins(0, dp(5), 0, dp(5));

        parent.addView(v, p);
    }

    LinearLayout section(String title, int i) {

        LinearLayout box = card(content);

        TextView head = text(box,
            (expanded[i] ? "▼ " : "▶ ") + title,
            18, BLUE, true);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(1);

        body.setVisibility(expanded[i]
            ? View.VISIBLE : View.GONE);

        box.addView(body);

        head.setOnClickListener(v -> {
            expanded[i] = !expanded[i];

            body.setVisibility(expanded[i]
                ? View.VISIBLE : View.GONE);

            head.setText(
                (expanded[i] ? "▼ " : "▶ ") + title);
        });

        return body;
    }

    void showCache() {

        String raw = prefs.getString("data", "");

        if (raw.isEmpty()) return;

        try {
            render(new JSONObject(raw));

            status.setText("Обновлено: " +
                date(prefs.getLong("updated", 0),
                "dd.MM.yyyy HH:mm"));

        } catch (Exception e) {
            status.setText("Ошибка обработки прогноза");
        }
    }

    void render(JSONObject data) throws Exception {

        JSONObject c = data.getJSONObject("current");
        JSONObject h = data.getJSONObject("hourly");
        JSONObject d = data.getJSONObject("daily");

        content.removeAllViews();

        LinearLayout box = card(content);

        int wc = c.optInt("weather_code", -1);

        text(box,
            icon(wc, c.optInt("is_day", 1) == 1)
            + " " + temp(c.optDouble("temperature_2m")),
            52, Color.WHITE, true);

        text(box, weather(wc), 20, Color.WHITE, false);

        text(box, "Ощущается: " +
            temp(c.optDouble("apparent_temperature")),
            17, MUTED, false);

        divider(box);

        text(box, "Ветер: " +
            dir(c.optDouble("wind_direction_10m")) +
            " " + num(c.optDouble("wind_speed_10m")) +
            " м/с", 17, Color.WHITE, false);

        text(box, "Порывы: " +
            num(c.optDouble("wind_gusts_10m")) +
            " м/с", 16, Color.WHITE, false);

        text(box, "Давление: " +
            integer(c.optDouble("surface_pressure")) +
            " гПа", 16, Color.WHITE, false);

        text(box, "Влажность: " +
            integer(c.optDouble("relative_humidity_2m")) +
            "%", 16, Color.WHITE, false);

        JSONArray times = h.getJSONArray("time");

        String now = date(System.currentTimeMillis(),
            "yyyy-MM-dd'T'HH':00'");

        int start = 0;

        while (start < times.length()
            && times.optString(start).compareTo(now) < 0)
            start++;

        LinearLayout first =
            section("Ближайшие 24 часа", 0);

        for (int i = start;
             i < Math.min(start + 24, times.length());
             i++)
            hour(first, h, i);

        LinearLayout second =
            section("Следующие сутки · 3 часа", 1);

        for (int i = start + 24;
             i < Math.min(start + 48, times.length());
             i += 3)
            hour(second, h, i);

        LinearLayout week =
            section("Прогноз на 7 дней", 2);

        JSONArray dates = d.getJSONArray("time");

        for (int i = 0; i < Math.min(7, dates.length()); i++) {

            String dt = dates.getString(i);

            SimpleDateFormat input =
                new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);

            SimpleDateFormat output =
                new SimpleDateFormat("EEE, dd.MM", new Locale("ru"));

            int code = (int)val(d, "weather_code", i);

            text(week,
                output.format(input.parse(dt)) + "  "
                + icon(code, true) + "  "
                + temp(val(d, "temperature_2m_min", i))
                + " / "
                + temp(val(d, "temperature_2m_max", i)),
                18, BLUE, true);

            text(week, weather(code) + " · Осадки "
                + integer(val(d,
                    "precipitation_probability_max", i))
                + "%", 13, MUTED, false);

            text(week, "Ветер "
                + dir(val(d, "wind_direction_10m_dominant", i))
                + " до " + num(val(d, "wind_speed_10m_max", i))
                + " м/с · Порывы "
                + num(val(d, "wind_gusts_10m_max", i)),
                13, MUTED, false);

            divider(week);
        }

        text(content,
            "Open-Meteo · Автообновление каждые 6 часов",
            12, MUTED, false);
    }

    void hour(LinearLayout box, JSONObject h, int i)
        throws Exception {

        String t = h.getJSONArray("time").getString(i);

        int wc = (int)val(h, "weather_code", i);

        text(box,
            t.substring(8, 10) + "." +
            t.substring(5, 7) + "  " +
            t.substring(11) + "   " +
            icon(wc, val(h, "is_day", i) == 1) + "   " +
            temp(val(h, "temperature_2m", i)),
            17, Color.WHITE, true);

        text(box,
            "Ветер " +
            dir(val(h, "wind_direction_10m", i)) +
            " " + num(val(h, "wind_speed_10m", i)) +
            " · Порывы " +
            num(val(h, "wind_gusts_10m", i)) + " м/с",
            13, MUTED, false);

        text(box,
            "Давл. " +
            integer(val(h, "surface_pressure", i)) +
            " гПа · Осадки " +
            integer(val(h, "precipitation_probability", i)) +
            "%",
            13, MUTED, false);

        divider(box);
    }
}
