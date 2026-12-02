package ua.kherson.weather;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.*;

public class WeatherObservations {

    private static final String STATION = "UKOH";

    private static final String API =
        "https://aviationweather.gov/api/data/metar"
        + "?ids=" + STATION
        + "&format=json&hours=24";

    private static final long HOUR = 3600000L;

    static SharedPreferences prefs(Context c) {

        return c.getSharedPreferences(
            "weather_observations",
            Context.MODE_PRIVATE);
    }

    public static int fetch(Context context) {

        int count = 0;

        try {

            java.net.HttpURLConnection conn =
                (java.net.HttpURLConnection)
                    new java.net.URL(API)
                    .openConnection();

            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);

            conn.setRequestProperty(
                "Accept", "application/json");

            StringBuilder response =
                new StringBuilder();

            try {

                int code = conn.getResponseCode();

                if (code == 204) {

                    setStatus(context,
                        "Нет свежих наблюдений UKOH");

                    return 0;
                }

                if (code != 200) {

                    setStatus(context,
                        "Источник недоступен: HTTP "
                        + code);

                    return 0;
                }

                try (java.io.BufferedReader reader =
                    new java.io.BufferedReader(
                        new java.io.InputStreamReader(
                            conn.getInputStream(),
                            "UTF-8"))) {

                    String line;

                    while ((line =
                        reader.readLine()) != null) {

                        response.append(line);
                    }
                }

            } finally {

                conn.disconnect();
            }

            JSONArray records =
                new JSONArray(response.toString());

            long latest = 0;

            double latestTemp = Double.NaN;

            long now = System.currentTimeMillis();

            for (int i = 0;
                i < records.length(); i++) {

                JSONObject item =
                    records.getJSONObject(i);

                String station =
                    item.optString("icaoId");

                if (!STATION.equals(station))
                    continue;

                double temperature =
                    item.optDouble("temp");

                long time =
                    item.optLong("obsTime", 0);

                if (time <= 0)
                    continue;

                if (time < 100000000000L)
                    time *= 1000L;

                if (!Double.isFinite(temperature)
                    || temperature < -70
                    || temperature > 65)
                    continue;

                if (time > now
                    || now - time > 24L * HOUR)
                    continue;

                WeatherAccuracy.saveObservation(
                    context,
                    time,
                    temperature,
                    "METAR " + STATION);

                count++;

                if (time > latest) {

                    latest = time;

                    latestTemp = temperature;
                }
            }

            if (count > 0) {

                saveLatest(
                    context,
                    latest,
                    latestTemp,
                    "METAR " + STATION);

                setStatus(context,
                    "Получено наблюдений: " + count);

            } else {

                setStatus(context,
                    "Нет свежих наблюдений Херсона");
            }

        } catch (Exception e) {

            setStatus(context,
                "Метеостанция недоступна");
        }

        return count;
    }

    public static boolean addManual(
        Context context,
        double temperature) {

        return addManual(
            context,
            System.currentTimeMillis(),
            temperature);
    }

    public static boolean addManual(
        Context context,
        long time,
        double temperature) {

        long now = System.currentTimeMillis();

        if (!Double.isFinite(temperature)
            || temperature < -70
            || temperature > 65
            || time > now
            || time < now - 10L * 24L * HOUR)
            return false;

        WeatherAccuracy.saveObservation(
            context,
            time,
            temperature,
            "manual");

        saveLatest(
            context,
            time,
            temperature,
            "Домашний термометр");

        return true;
    }

    public static boolean addTwoSensors(
        Context context,
        double first,
        double second) {

        if (!Double.isFinite(first)
            || !Double.isFinite(second)
            || first < -70
            || first > 65
            || second < -70
            || second > 65)
            return false;

        double average =
            (first + second) / 2.0;

        return addManual(context, average);
    }

    static synchronized void saveLatest(
        Context context,
        long time,
        double temperature,
        String source) {

        SharedPreferences p = prefs(context);

        long previous =
            p.getLong("latest_time", 0);

        if (time < previous)
            return;

        p.edit()
            .putLong("latest_time", time)
            .putString("latest_temperature",
                Double.toString(temperature))
            .putString("latest_source", source)
            .apply();
    }

    static void setStatus(
        Context context,
        String status) {

        prefs(context).edit()
            .putString("station_status", status)
            .putLong("last_attempt",
                System.currentTimeMillis())
            .apply();
    }

    public static String status(Context context) {

        return prefs(context).getString(
            "station_status",
            "Ожидание наблюдений");
    }

    public static double latestTemperature(
        Context context) {

        try {

            return Double.parseDouble(
                prefs(context).getString(
                    "latest_temperature", "NaN"));

        } catch (Exception e) {

            return Double.NaN;
        }
    }

    public static long latestTime(
        Context context) {

        return prefs(context).getLong(
            "latest_time", 0);
    }

    public static String latestSource(
        Context context) {

        return prefs(context).getString(
            "latest_source", "Нет данных");
    }

    public static boolean isFresh(
        Context context) {

        long time = latestTime(context);

        long age =
            System.currentTimeMillis() - time;

        return time > 0
            && age >= 0
            && age <= 2L * HOUR;
    }
}
