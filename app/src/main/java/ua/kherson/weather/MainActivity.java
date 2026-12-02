package ua.kherson.weather;

import android.app.*;
import android.app.job.JobScheduler;
import android.content.*;
import android.os.*;
import android.graphics.*;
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
    static final int WHITE = Color.WHITE;

    static final long INTERVAL = 10800000L;

    static final String BASE =
        "https://api.open-meteo.com/v1/forecast"
        + "?latitude=46.6354&longitude=32.6169"
        + "&timezone=Europe%2FKyiv"
        + "&wind_speed_unit=ms";

    static final String API = BASE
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
        + "wind_direction_10m_dominant,sunrise,sunset"
        + "&forecast_days=7";

    static final String[] MODELS = {
        "ecmwf_ifs025",
        "icon_global",
        "gfs_global",
        "gem_global",
        "ukmo_global_deterministic_10km"
    };

    static final String[] NAMES = {
        "ECMWF", "ICON", "GFS", "GEM", "UKMO"
    };

    LinearLayout root, content;
    TextView status;
    Button refresh;

    SharedPreferences prefs;

    boolean[] expanded = {
        false, false, true,
        false, false, false, false
    };

    Handler handler = new Handler(
        Looper.getMainLooper());

    Runnable timer = new Runnable() {
        public void run() {

            long updated = prefs.getLong(
                "updated", 0);

            if (System.currentTimeMillis()
                - updated >= INTERVAL) {

                WeatherWorker.refreshNow(
                    MainActivity.this);
            }

            handler.postDelayed(this, 60000);
        }
    };

    SharedPreferences.OnSharedPreferenceChangeListener
        listener = (p, key) -> {

            if ("updated".equals(key)
                || "models".equals(key)
                || "history".equals(key)) {

                runOnUiThread(() -> showCache());
            }
        };

    @Override
    public void onCreate(Bundle state) {

        super.onCreate(state);

        prefs = cache(this);

        JobScheduler old = (JobScheduler)
            getSystemService(JOB_SCHEDULER_SERVICE);

        if (old != null) old.cancel(120);

        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);

        root = new LinearLayout(this);
        root.setOrientation(1);
        root.setPadding(
            dp(14), dp(16), dp(14), dp(24));

        scroll.addView(root);
        setContentView(scroll);

        text(root, "Херсон", 32, WHITE, true);

        status = text(root,
            "Загрузка прогноза...",
            13, MUTED, false);

        refresh = new Button(this);

        refresh.setText("↻ Обновить прогноз");
        refresh.setAllCaps(false);
        refresh.setTextColor(WHITE);
        refresh.setBackground(shape(PANEL, 12));

        refresh.setOnClickListener(v -> {

            status.setText("Обновление прогноза...");

            WeatherWorker.refreshNow(this);
        });

        root.addView(refresh);

        content = new LinearLayout(this);
        content.setOrientation(1);

        root.addView(content);

        WeatherWorker.schedule(this);

        showCache();
    }

    @Override
    protected void onResume() {

        super.onResume();

        prefs.registerOnSharedPreferenceChangeListener(
            listener);

        showCache();

        WeatherWorker.refreshNow(this);

        handler.removeCallbacks(timer);
        handler.postDelayed(timer, 60000);
    }

    @Override
    protected void onPause() {

        handler.removeCallbacks(timer);

        prefs.unregisterOnSharedPreferenceChangeListener(
            listener);

        super.onPause();
    }

    static SharedPreferences cache(Context c) {

        return c.getSharedPreferences(
            "weather_cache", Context.MODE_PRIVATE);
    }

    static JSONObject request(String url)
        throws Exception {

        HttpURLConnection conn =
            (HttpURLConnection)
                new URL(url).openConnection();

        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);

        try {

            if (conn.getResponseCode() != 200)
                throw new IOException(
                    "HTTP " + conn.getResponseCode());

            StringBuilder sb = new StringBuilder();

            try (BufferedReader r =
                new BufferedReader(
                    new InputStreamReader(
                        conn.getInputStream(), "UTF-8"))) {

                String line;

                while ((line = r.readLine()) != null)
                    sb.append(line);
            }

            return new JSONObject(sb.toString());

        } finally {

            conn.disconnect();
        }
    }

    static JSONObject fetch() throws Exception {

        JSONObject data = request(API);

        data.getJSONObject("current");
        data.getJSONObject("hourly");
        data.getJSONObject("daily");

        return data;
    }

    static synchronized void save(
        Context context, JSONObject data) {

        SharedPreferences p = cache(context);

        long now = System.currentTimeMillis();

        try {

            JSONArray history = new JSONArray(
                p.getString("history", "[]"));

            JSONObject c = data.getJSONObject("current");

            JSONObject item = new JSONObject();

            item.put("time", now);
            item.put("temperature",
                c.optDouble("temperature_2m"));

            item.put("pressure",
                c.optDouble("surface_pressure"));

            item.put("wind",
                c.optDouble("wind_speed_10m"));

            long last = history.length() == 0 ? 0 :
                history.getJSONObject(
                    history.length() - 1)
                    .optLong("time");

            if (now - last >= 1800000L) {

                history.put(item);
            }

            JSONArray clean = new JSONArray();

            for (int i = 0; i < history.length(); i++) {

                JSONObject old =
                    history.getJSONObject(i);

                if (now - old.optLong("time")
                    <= 30L * 86400000L) {

                    clean.put(old);
                }
            }

            p.edit()
                .putString("history", clean.toString())
                .apply();

        } catch (Exception ignored) {}

        p.edit()
            .putString("data", data.toString())
            .putLong("updated", now)
            .apply();

        WeatherWidget.updateAll(context);
    }

    static void fetchModels(Context context) {

        SharedPreferences p = cache(context);

        JSONArray models = new JSONArray();

        for (int i = 0; i < MODELS.length; i++) {

            try {

                String url = BASE
                    + "&hourly=temperature_2m,"
                    + "wind_speed_10m,surface_pressure"
                    + "&daily=temperature_2m_max,"
                    + "temperature_2m_min"
                    + "&forecast_days=2"
                    + "&models=" + MODELS[i];

                JSONObject result = request(url);

                JSONObject item = new JSONObject();

                item.put("name", NAMES[i]);
                item.put("data", result);

                models.put(item);

            } catch (Exception e) {

                try {

                    JSONObject item = new JSONObject();

                    item.put("name", NAMES[i]);
                    item.put("error", true);

                    models.put(item);

                } catch (Exception ignored) {}
            }
        }

        p.edit()
            .putString("models", models.toString())
            .putLong("models_updated",
                System.currentTimeMillis())
            .apply();
    }

    static String date(long time, String pattern) {

        SimpleDateFormat f = new SimpleDateFormat(
            pattern, new Locale("ru"));

        f.setTimeZone(
            TimeZone.getTimeZone("Europe/Kyiv"));

        return f.format(new Date(time));
    }

    static String temp(double n) {

        if (Double.isNaN(n)) return "—";

        return String.format(
            Locale.ROOT, "%+.0f°", n);
    }

    static String num(double n) {

        if (Double.isNaN(n)) return "—";

        return String.format(
            Locale.ROOT, "%.1f", n);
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
            || c == 85 || c == 86)
            return "❄️";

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

    static double val(
        JSONObject o, String key, int i) {

        JSONArray a = o.optJSONArray(key);

        return a == null ?
            Double.NaN : a.optDouble(i);
    }

    static String timeOnly(String s) {

        return s.length() >= 16 ?
            s.substring(11, 16) : "—";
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

    TextView text(
        LinearLayout parent, String value,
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

        box.setPadding(
            dp(12), dp(10), dp(12), dp(10));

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

            status.setText(
                "Ошибка обработки прогноза");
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
            52, WHITE, true);

        text(box, weather(wc), 20, WHITE, false);

        text(box, "Ощущается: " +
            temp(c.optDouble("apparent_temperature")),
            17, MUTED, false);

        divider(box);

        text(box, "Ветер: " +
            dir(c.optDouble("wind_direction_10m"))
            + " " + num(c.optDouble("wind_speed_10m"))
            + " м/с", 17, WHITE, false);

        text(box, "Порывы: " +
            num(c.optDouble("wind_gusts_10m"))
            + " м/с", 16, WHITE, false);

        text(box, "Давление: " +
            integer(c.optDouble("surface_pressure"))
            + " гПа", 16, WHITE, false);

        text(box, "Влажность: " +
            integer(c.optDouble("relative_humidity_2m"))
            + "%", 16, WHITE, false);

        divider(box);

        JSONArray rise = d.optJSONArray("sunrise");
        JSONArray set = d.optJSONArray("sunset");

        if (rise != null && set != null) {

            text(box, "🌅 Восход: " +
                timeOnly(rise.optString(0))
                + "     🌇 Закат: " +
                timeOnly(set.optString(0)),
                15, WHITE, false);
        }

        JSONArray times = h.getJSONArray("time");

        String now = date(System.currentTimeMillis(),
            "yyyy-MM-dd'T'HH':00'");

        int start = 0;

        while (start < times.length()
            && times.optString(start)
                .compareTo(now) < 0) {

            start++;
        }

        LinearLayout first =
            section("Ближайшие 24 часа", 0);

        for (int i = start;
            i < Math.min(start + 24, times.length());
            i++) {

            hour(first, h, i);
        }

        LinearLayout second =
            section("Следующие сутки · 3 часа", 1);

        for (int i = start + 24;
            i < Math.min(start + 48, times.length());
            i += 3) {

            hour(second, h, i);
        }

        LinearLayout week =
            section("Прогноз на 7 дней", 2);

        JSONArray dates = d.getJSONArray("time");

        for (int i = 0;
            i < Math.min(7, dates.length()); i++) {

            SimpleDateFormat input =
                new SimpleDateFormat(
                    "yyyy-MM-dd", Locale.ROOT);

            SimpleDateFormat output =
                new SimpleDateFormat(
                    "EEE, dd.MM", new Locale("ru"));

            int code = (int)val(d, "weather_code", i);

            text(week,
                output.format(
                    input.parse(dates.getString(i)))
                + "  " + icon(code, true) + "  "
                + temp(val(d, "temperature_2m_min", i))
                + " / "
                + temp(val(d, "temperature_2m_max", i)),
                18, BLUE, true);

            text(week, weather(code) + " · Осадки "
                + integer(val(d,
                    "precipitation_probability_max", i))
                + "%", 13, MUTED, false);

            text(week, "Ветер "
                + dir(val(d,
                    "wind_direction_10m_dominant", i))
                + " до "
                + num(val(d, "wind_speed_10m_max", i))
                + " м/с · Порывы "
                + num(val(d, "wind_gusts_10m_max", i))
                + " м/с",
                13, MUTED, false);

            divider(week);
        }

        LinearLayout graphs =
            section("📈 Графики на 24 часа", 3);

        addGraph(graphs, h, start,
            "Температура, °C",
            "temperature_2m", 0xffffb454);

        addGraph(graphs, h, start,
            "Давление, гПа",
            "surface_pressure", BLUE);

        addGraph(graphs, h, start,
            "Ветер, м/с",
            "wind_speed_10m", 0xff75e0a5);

        text(graphs, "Направление ветра",
            15, WHITE, true);

        for (int i = start;
            i < Math.min(start + 24, times.length());
            i += 3) {

            text(graphs,
                timeOnly(times.optString(i))
                + "  " +
                dir(val(h, "wind_direction_10m", i))
                + "  " +
                num(val(h, "wind_speed_10m", i))
                + " м/с",
                13, MUTED, false);
        }

        LinearLayout models =
            section("🌍 Сравнение моделей", 4);

        renderModels(models);

        LinearLayout history =
            section("📊 История и точность", 5);

        renderHistory(history);

        LinearLayout settings =
            section("⚙ Настройки виджета", 6);

        int opacity = prefs.getInt(
            "widget_opacity", 90);

        TextView label = text(settings,
            "Непрозрачность: " + opacity + "%",
            16, WHITE, false);

        SeekBar seek = new SeekBar(this);

        seek.setMax(100);
        seek.setProgress(opacity);

        settings.addView(seek);

        seek.setOnSeekBarChangeListener(
            new SeekBar.OnSeekBarChangeListener() {

                public void onProgressChanged(
                    SeekBar s, int value, boolean user) {

                    label.setText(
                        "Непрозрачность: " + value + "%");
                }

                public void onStartTrackingTouch(
                    SeekBar s) {}

                public void onStopTrackingTouch(
                    SeekBar s) {

                    prefs.edit()
                        .putInt("widget_opacity",
                            s.getProgress())
                        .apply();

                    WeatherWidget.updateAll(
                        MainActivity.this);
                }
            });

        text(settings,
            "Автообновление каждые 3 часа",
            14, MUTED, false);

        Button battery = new Button(this);

        battery.setAllCaps(false);

        battery.setText(
            "Настройки батареи приложения");

        battery.setOnClickListener(v -> {

            Intent intent = new Intent(
                android.provider.Settings
                    .ACTION_APPLICATION_DETAILS_SETTINGS);

            intent.setData(android.net.Uri.parse(
                "package:" + getPackageName()));

            startActivity(intent);
        });

        settings.addView(battery);

        text(content,
            "Open-Meteo · Версия 2.0",
            12, MUTED, false);
    }

    void hour(LinearLayout box, JSONObject h, int i)
        throws Exception {

        String t = h.getJSONArray("time").getString(i);

        int wc = (int)val(h, "weather_code", i);

        text(box,
            t.substring(8, 10) + "."
            + t.substring(5, 7) + "  "
            + timeOnly(t) + "   "
            + icon(wc, val(h, "is_day", i) == 1)
            + "   " + temp(val(h, "temperature_2m", i)),
            17, WHITE, true);

        text(box, "Ветер "
            + dir(val(h, "wind_direction_10m", i))
            + " " + num(val(h, "wind_speed_10m", i))
            + " · Порывы "
            + num(val(h, "wind_gusts_10m", i))
            + " м/с", 13, MUTED, false);

        text(box, "Давл. "
            + integer(val(h, "surface_pressure", i))
            + " гПа · Осадки "
            + integer(val(h,
                "precipitation_probability", i))
            + "%", 13, MUTED, false);

        divider(box);
    }

    void renderModels(LinearLayout box) {

        try {

            JSONArray models = new JSONArray(
                prefs.getString("models", "[]"));

            if (models.length() == 0) {

                text(box,
                    "Ожидание данных погодных моделей",
                    14, MUTED, false);

                return;
            }

            for (int i = 0; i < models.length(); i++) {

                JSONObject item =
                    models.getJSONObject(i);

                text(box, item.optString("name"),
                    17, BLUE, true);

                if (item.optBoolean("error")) {

                    text(box, "Источник недоступен",
                        13, MUTED, false);

                    continue;
                }

                JSONObject d = item
                    .getJSONObject("data")
                    .getJSONObject("daily");

                text(box, "Сегодня: "
                    + temp(val(d,
                        "temperature_2m_min", 0))
                    + " / "
                    + temp(val(d,
                        "temperature_2m_max", 0)),
                    16, WHITE, false);

                text(box, "Завтра: "
                    + temp(val(d,
                        "temperature_2m_min", 1))
                    + " / "
                    + temp(val(d,
                        "temperature_2m_max", 1)),
                    16, WHITE, false);

                divider(box);
            }

            text(box, "Обновлено: " +
                date(prefs.getLong(
                    "models_updated", 0), "dd.MM HH:mm"),
                12, MUTED, false);

        } catch (Exception e) {

            text(box, "Нет данных для сравнения",
                14, MUTED, false);
        }
    }

    void renderHistory(LinearLayout box) {

        try {

            JSONArray history = new JSONArray(
                prefs.getString("history", "[]"));

            text(box, "Записей: " + history.length(),
                16, BLUE, true);

            text(box,
                "История расчётной погоды Open-Meteo",
                13, MUTED, false);

            text(box,
                "Хранение данных: 30 дней",
                13, MUTED, false);

            int start = Math.max(
                0, history.length() - 48);

            double[] values =
                new double[history.length() - start];

            String[] labels =
                new String[values.length];

            for (int i = start;
                i < history.length(); i++) {

                JSONObject item =
                    history.getJSONObject(i);

                values[i - start] =
                    item.optDouble("temperature");

                labels[i - start] =
                    date(item.optLong("time"),
                        "dd.MM HH:mm");
            }

            if (values.length > 1) {

                text(box, "История температуры, °C",
                    15, WHITE, true);

                box.addView(new Graph(
                    values, labels, 0xffffb454),
                    new LinearLayout.LayoutParams(
                        -1, dp(190)));
            }

            for (int i = history.length() - 1;
                i >= Math.max(0, history.length() - 8);
                i--) {

                JSONObject item =
                    history.getJSONObject(i);

                text(box,
                    date(item.optLong("time"),
                        "dd.MM HH:mm")
                    + "   "
                    + temp(item.optDouble("temperature"))
                    + "   "
                    + integer(item.optDouble("pressure"))
                    + " гПа",
                    13, WHITE, false);
            }

            divider(box);

            text(box, "Рейтинг точности",
                17, BLUE, true);

            text(box,
                "Для расчёта необходимы независимые "
                + "фактические наблюдения. "
                + "Рейтинг пока не рассчитан.",
                14, MUTED, false);

        } catch (Exception ignored) {}
    }

    void addGraph(LinearLayout box,
        JSONObject h, int start,
        String title, String key, int color) {

        JSONArray times = h.optJSONArray("time");

        if (times == null) return;

        int count = Math.min(
            24, times.length() - start);

        if (count < 2) return;

        double[] values = new double[count];

        String[] labels = new String[count];

        for (int i = 0; i < count; i++) {

            values[i] = val(h, key, start + i);

            labels[i] = timeOnly(
                times.optString(start + i));
        }

        text(box, title, 16, WHITE, true);

        box.addView(new Graph(
            values, labels, color),
            new LinearLayout.LayoutParams(
                -1, dp(190)));
    }

    class Graph extends View {

        double[] values;
        String[] labels;

        int color;

        Paint p = new Paint(
            Paint.ANTI_ALIAS_FLAG);

        Graph(double[] v, String[] l, int c) {

            super(MainActivity.this);

            values = v;
            labels = l;
            color = c;
        }

        @Override
        protected void onDraw(Canvas canvas) {

            super.onDraw(canvas);

            if (values.length < 2) return;

            double min = Double.POSITIVE_INFINITY;
            double max = Double.NEGATIVE_INFINITY;

            for (double v : values) {

                if (Double.isNaN(v)) continue;

                min = Math.min(min, v);
                max = Math.max(max, v);
            }

            if (!Double.isFinite(min)) return;

            if (max == min) {

                max += 1;
                min -= 1;
            }

            float left = dp(45);
            float right = getWidth() - dp(12);
            float top = dp(15);
            float bottom = getHeight() - dp(30);

            p.setTextSize(dp(10));
            p.setStrokeWidth(dp(1));

            for (int i = 0; i <= 4; i++) {

                float y = top
                    + (bottom - top) * i / 4f;

                double value = max
                    - (max - min) * i / 4.0;

                p.setColor(0xff344658);

                canvas.drawLine(
                    left, y, right, y, p);

                p.setColor(MUTED);

                canvas.drawText(
                    num(value), 0, y + dp(3), p);
            }

            p.setColor(color);
            p.setStrokeWidth(dp(2));

            for (int i = 1; i < values.length; i++) {

                if (Double.isNaN(values[i])
                    || Double.isNaN(values[i - 1]))
                    continue;

                float x1 = left + (right - left)
                    * (i - 1) / (values.length - 1);

                float x2 = left + (right - left)
                    * i / (values.length - 1);

                float y1 = bottom - (float)(
                    (values[i - 1] - min)
                    / (max - min)) * (bottom - top);

                float y2 = bottom - (float)(
                    (values[i] - min)
                    / (max - min)) * (bottom - top);

                canvas.drawLine(
                    x1, y1, x2, y2, p);

                canvas.drawCircle(
                    x2, y2, dp(2), p);
            }

            p.setColor(MUTED);

            for (int i = 0; i < 4; i++) {

                int index = i
                    * (values.length - 1) / 3;

                float x = left + (right - left)
                    * index / (values.length - 1);

                String label = labels[index];

                if (label.length() > 5)
                    label = label.substring(
                        label.length() - 5);

                float w = p.measureText(label);

                x = Math.max(0,
                    Math.min(x - w / 2,
                        getWidth() - w));

                canvas.drawText(label, x,
                    bottom + dp(18), p);
            }
        }
    }
}
