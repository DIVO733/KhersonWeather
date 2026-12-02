package ua.kherson.weather;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.*;

import java.text.SimpleDateFormat;
import java.util.*;

public class WeatherAccuracy {

    static final long HOUR = 3600000L;
    static final long DAY = 24L * HOUR;
    static final long WINDOW = 10L * DAY;

    static final String[] NAMES = {
        "ECMWF", "ICON", "GFS", "GEM", "UKMO"
    };

    static SharedPreferences prefs(Context c) {

        return c.getSharedPreferences(
            "weather_accuracy",
            Context.MODE_PRIVATE);
    }

    static JSONObject read(Context c, String key) {

        try {

            return new JSONObject(
                prefs(c).getString(key, "{}"));

        } catch (Exception e) {

            return new JSONObject();
        }
    }

    static long hour(long time) {

        return time / HOUR * HOUR;
    }

    static long parseTime(String time)
        throws Exception {

        SimpleDateFormat f =
            new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm",
                Locale.ROOT);

        f.setTimeZone(
            TimeZone.getTimeZone("Europe/Kyiv"));

        f.setLenient(false);

        return f.parse(time).getTime();
    }

    public static synchronized void saveForecasts(
        Context c, JSONArray models) {

        JSONObject forecasts =
            read(c, "forecasts");

        long now = System.currentTimeMillis();

        for (int i = 0; i < models.length(); i++) {

            try {

                JSONObject model =
                    models.getJSONObject(i);

                if (model.optBoolean("error"))
                    continue;

                String name =
                    model.getString("name");

                JSONObject hourly = model
                    .getJSONObject("data")
                    .getJSONObject("hourly");

                JSONArray times =
                    hourly.getJSONArray("time");

                JSONArray temperatures =
                    hourly.getJSONArray(
                        "temperature_2m");

                for (int j = 0;
                    j < times.length(); j++) {

                    long target = hour(parseTime(
                        times.getString(j)));

                    long lead = target - now;

                    if (lead < 24L * HOUR
                        || lead > 27L * HOUR)
                        continue;

                    double value =
                        temperatures.optDouble(j);

                    if (!Double.isFinite(value))
                        continue;

                    String key =
                        String.valueOf(target);

                    JSONObject record =
                        forecasts.optJSONObject(key);

                    if (record == null) {

                        record = new JSONObject();

                        forecasts.put(key, record);
                    }

                    JSONObject previous =
                        record.optJSONObject(name);

                    if (previous != null) {

                        long oldLead = previous
                            .optLong("lead");

                        if (oldLead <= lead)
                            continue;
                    }

                    JSONObject item =
                        new JSONObject();

                    item.put("temperature", value);
                    item.put("issued", now);
                    item.put("lead", lead);

                    record.put(name, item);
                }

            } catch (Exception ignored) {}
        }

        clean(forecasts, now - WINDOW - DAY);

        prefs(c).edit()
            .putString(
                "forecasts", forecasts.toString())
            .apply();
    }

    public static synchronized void saveObservation(
        Context c, long time,
        double temperature, String source) {

        if (!Double.isFinite(temperature)
            || temperature < -70
            || temperature > 65
            || time > System.currentTimeMillis())
            return;

        try {

            JSONObject observations =
                read(c, "observations");

            long target = hour(time + HOUR / 2);

            String key = String.valueOf(target);

            JSONObject previous =
                observations.optJSONObject(key);

            boolean manual =
                "manual".equals(source);

            if (previous != null
                && "manual".equals(
                    previous.optString("source"))
                && !manual)
                return;

            if (previous != null
                && manual == "manual".equals(
                    previous.optString("source"))) {

                long oldDistance = Math.abs(
                    previous.optLong("time")
                    - target);

                long newDistance =
                    Math.abs(time - target);

                if (oldDistance < newDistance)
                    return;
            }

            JSONObject item = new JSONObject();

            item.put("temperature", temperature);
            item.put("time", time);
            item.put("source", source);

            observations.put(key, item);

            clean(observations,
                System.currentTimeMillis()
                - WINDOW - DAY);

            prefs(c).edit()
                .putString("observations",
                    observations.toString())
                .apply();

        } catch (Exception ignored) {}
    }

    static void clean(
        JSONObject data, long cutoff) {

        Iterator<String> keys = data.keys();

        ArrayList<String> remove =
            new ArrayList<>();

        while (keys.hasNext()) {

            String key = keys.next();

            try {

                if (Long.parseLong(key) < cutoff)
                    remove.add(key);

            } catch (Exception e) {

                remove.add(key);
            }
        }

        for (String key : remove)
            data.remove(key);
    }

    public static class Score {

        public String name;

        public int count;

        public double mae;

        public double rmse;

        public double bias;

        public int days;

        Score(String name) {

            this.name = name;
        }
    }

    public static ArrayList<Score> ranking(
        Context c) {

        JSONObject forecasts =
            read(c, "forecasts");

        JSONObject observations =
            read(c, "observations");

        ArrayList<Score> result =
            new ArrayList<>();

        long now = System.currentTimeMillis();

        ArrayList<String> common =
            new ArrayList<>();

        Iterator<String> keys =
            observations.keys();

        while (keys.hasNext()) {

            String key = keys.next();

            try {

                long time = Long.parseLong(key);

                if (time < now - WINDOW
                    || time > now)
                    continue;

                JSONObject record =
                    forecasts.optJSONObject(key);

                JSONObject observation =
                    observations.optJSONObject(key);

                if (record == null
                    || observation == null)
                    continue;

                if (!Double.isFinite(
                    observation.optDouble(
                        "temperature")))
                    continue;

                boolean complete = true;

                for (String name : NAMES) {

                    JSONObject item =
                        record.optJSONObject(name);

                    if (item == null
                        || !Double.isFinite(
                            item.optDouble(
                                "temperature"))) {

                        complete = false;
                        break;
                    }
                }

                if (complete)
                    common.add(key);

            } catch (Exception ignored) {}
        }

        for (String name : NAMES) {

            Score score = new Score(name);

            double absolute = 0;
            double squared = 0;
            double signed = 0;

            HashSet<String> days =
                new HashSet<>();

            for (String key : common) {

                try {

                    double actual = observations
                        .getJSONObject(key)
                        .getDouble("temperature");

                    double predicted = forecasts
                        .getJSONObject(key)
                        .getJSONObject(name)
                        .getDouble("temperature");

                    double error =
                        predicted - actual;

                    absolute += Math.abs(error);
                    squared += error * error;
                    signed += error;

                    score.count++;

                    days.add(MainActivity.date(
                        Long.parseLong(key),
                        "yyyy-MM-dd"));

                } catch (Exception ignored) {}
            }

            score.days = days.size();

            if (score.count > 0) {

                score.mae =
                    absolute / score.count;

                score.rmse = Math.sqrt(
                    squared / score.count);

                score.bias =
                    signed / score.count;

            } else {

                score.mae = Double.NaN;
                score.rmse = Double.NaN;
                score.bias = Double.NaN;
            }

            result.add(score);
        }

        Collections.sort(result, (a, b) -> {

            if (a.count == 0 && b.count == 0)
                return 0;

            if (a.count == 0) return 1;
            if (b.count == 0) return -1;

            return Double.compare(a.mae, b.mae);
        });

        return result;
    }

    public static String bestModel(Context c) {

        ArrayList<Score> scores = ranking(c);

        if (scores.isEmpty())
            return "auto";

        Score best = scores.get(0);

        if (best.count < 24
            || best.days < 3
            || !Double.isFinite(best.mae))
            return "auto";

        return best.name;
    }

    public static void setSelectedModel(
        Context c, String model) {

        prefs(c).edit()
            .putString("selected_model", model)
            .apply();
    }

    public static String selectedModel(
        Context c) {

        String selected = prefs(c)
            .getString("selected_model", "auto");

        if ("auto".equals(selected))
            return bestModel(c);

        return selected;
    }

    public static JSONArray chartData(Context c) {

        JSONObject forecasts =
            read(c, "forecasts");

        JSONObject observations =
            read(c, "observations");

        JSONArray result = new JSONArray();

        long cutoff =
            System.currentTimeMillis() - WINDOW;

        TreeSet<Long> times =
            new TreeSet<>();

        Iterator<String> keys =
            observations.keys();

        while (keys.hasNext()) {

            try {

                long time =
                    Long.parseLong(keys.next());

                if (time >= cutoff)
                    times.add(time);

            } catch (Exception ignored) {}
        }

        for (long time : times) {

            try {

                String key = String.valueOf(time);

                JSONObject observation =
                    observations.getJSONObject(key);

                JSONObject row = new JSONObject();

                row.put("time", time);

                row.put("actual",
                    observation.getDouble(
                        "temperature"));

                JSONObject record =
                    forecasts.optJSONObject(key);

                if (record != null) {

                    for (String name : NAMES) {

                        JSONObject model =
                            record.optJSONObject(name);

                        if (model != null) {

                            row.put(name,
                                model.getDouble(
                                    "temperature"));
                        }
                    }
                }

                result.put(row);

            } catch (Exception ignored) {}
        }

        return result;
    }
}
