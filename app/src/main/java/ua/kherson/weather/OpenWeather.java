
package ua.kherson.weather;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public final class OpenWeather {

    public static final String NAME = "OpenWeather";

    private static final String PREFS = "openweather_settings";

    private static final String BASE =
            "https://api.openweathermap.org/data/2.5/";

    private static final String LOCATION =
            "lat=46.6354&lon=32.6169&units=metric&lang=ru";

    private OpenWeather() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(
                PREFS, Context.MODE_PRIVATE);
    }

    public static void saveKey(Context context, String key) {
        prefs(context).edit()
                .putString("api_key", key == null ? "" : key.trim())
                .remove("status")
                .apply();
    }

    public static String getKey(Context context) {
        return prefs(context).getString("api_key", "");
    }

    public static void clearKey(Context context) {
        prefs(context).edit()
                .remove("api_key")
                .remove("status")
                .putBoolean("enabled", false)
                .apply();
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit()
                .putBoolean("enabled", enabled)
                .apply();
    }

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean("enabled", true)
                && !getKey(context).isEmpty();
    }

    public static String getStatus(Context context) {
        return prefs(context).getString(
                "status", "API-ключ не проверен");
    }

    private static void setStatus(Context context, String status) {
        prefs(context).edit()
                .putString("status", status)
                .apply();
    }

    private static JSONObject request(
            String endpoint, String key) throws Exception {

        if (key == null || key.trim().isEmpty()) {
            throw new Exception("API-ключ не указан");
        }

        String address = BASE + endpoint + "?"
                + LOCATION + "&appid="
                + URLEncoder.encode(key.trim(), "UTF-8");

        HttpURLConnection connection =
                (HttpURLConnection) new URL(address).openConnection();

        connection.setRequestMethod("GET");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(15000);
        connection.setRequestProperty(
                "Accept", "application/json");

        try {
            int code = connection.getResponseCode();

            if (code == 401) {
                throw new Exception(
                        "Недействительный API-ключ");
            }

            if (code == 403) {
                throw new Exception(
                        "Нет доступа к данным API");
            }

            if (code == 429) {
                throw new Exception(
                        "Превышен лимит запросов");
            }

            if (code != 200) {
                throw new Exception(
                        "Ошибка OpenWeather: HTTP " + code);
            }

            StringBuilder result = new StringBuilder();

            try (InputStream stream = connection.getInputStream();
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(stream, "UTF-8"))) {

                String line;

                while ((line = reader.readLine()) != null) {
                    result.append(line);
                }
            }

            return new JSONObject(result.toString());

        } finally {
            connection.disconnect();
        }
    }

    public static boolean checkKey(Context context) {

        try {
            JSONObject current =
                    request("weather", getKey(context));

            JSONObject forecast =
                    request("forecast", getKey(context));

            if (current.optJSONObject("main") == null
                    || forecast.optJSONArray("list") == null
                    || forecast.getJSONArray("list").length() == 0) {

                setStatus(context, "Некорректный ответ API");
                return false;
            }

            setStatus(context, "API работает");
            return true;

        } catch (Exception e) {
            setStatus(context, safeError(e));
            return false;
        }
    }

    public static JSONObject fetchCurrent(
            Context context) throws Exception {

        if (!isEnabled(context)) {
            throw new Exception("OpenWeather отключён");
        }

        return request("weather", getKey(context));
    }

    public static JSONObject fetchForecast(
            Context context) throws Exception {

        if (!isEnabled(context)) {
            throw new Exception("OpenWeather отключён");
        }

        return request("forecast", getKey(context));
    }

    private static String safeError(Exception e) {

        if (e instanceof java.io.IOException) {
            return "Ошибка сетевого подключения";
        }

        String message = e.getMessage();

        if (message == null || message.contains("http")) {
            return "Ошибка получения данных";
        }

        return message;
    }

    private static String formatTime(long seconds) {

        SimpleDateFormat format = new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm", Locale.US);

        format.setTimeZone(
                TimeZone.getTimeZone("Europe/Kyiv"));

        return format.format(new Date(seconds * 1000L));
    }

    private static void addNumber(
            JSONArray array, JSONObject object, String key) {

        double value = object.optDouble(key, Double.NaN);

        if (Double.isNaN(value) || Double.isInfinite(value)) {
            array.put(JSONObject.NULL);
        } else {
            try {
    array.put(value);
} catch (org.json.JSONException e) {
    array.put(org.json.JSONObject.NULL);
}
        }
    }

    public static JSONObject fetchModel(Context context) {

        JSONObject model = new JSONObject();

        try {
            model.put("name", NAME);

            if (!isEnabled(context)) {
                model.put("disabled", true);
                return model;
            }

            JSONObject response = fetchForecast(context);
            JSONArray list = response.getJSONArray("list");

            JSONArray time = new JSONArray();
            JSONArray temperature = new JSONArray();
            JSONArray feelsLike = new JSONArray();
            JSONArray humidity = new JSONArray();
            JSONArray pressure = new JSONArray();
            JSONArray surfacePressure = new JSONArray();
            JSONArray windSpeed = new JSONArray();
            JSONArray windDirection = new JSONArray();
            JSONArray windGusts = new JSONArray();
            JSONArray precipitation = new JSONArray();

            for (int i = 0; i < list.length(); i++) {

                JSONObject item = list.getJSONObject(i);

                long timestamp = item.optLong("dt", 0);

                if (timestamp <= 0) {
                    continue;
                }

                JSONObject main = item.optJSONObject("main");
                JSONObject wind = item.optJSONObject("wind");

                if (main == null) {
                    continue;
                }

                if (wind == null) {
                    wind = new JSONObject();
                }

                time.put(formatTime(timestamp));

                addNumber(temperature, main, "temp");
                addNumber(feelsLike, main, "feels_like");
                addNumber(humidity, main, "humidity");
                addNumber(pressure, main, "pressure");
                addNumber(surfacePressure, main, "grnd_level");

                addNumber(windSpeed, wind, "speed");
                addNumber(windDirection, wind, "deg");
                addNumber(windGusts, wind, "gust");

                double pop = item.optDouble("pop", Double.NaN);

                if (Double.isNaN(pop)) {
                    precipitation.put(JSONObject.NULL);
                } else {
                    precipitation.put(pop * 100.0);
                }
            }

            if (time.length() == 0) {
                throw new Exception("Прогноз отсутствует");
            }

            JSONObject hourly = new JSONObject();

            hourly.put("time", time);
            hourly.put("temperature_2m", temperature);
            hourly.put("apparent_temperature", feelsLike);
            hourly.put("relative_humidity_2m", humidity);
            hourly.put("pressure_msl", pressure);
            hourly.put("surface_pressure", surfacePressure);
            hourly.put("wind_speed_10m", windSpeed);
            hourly.put("wind_direction_10m", windDirection);
            hourly.put("wind_gusts_10m", windGusts);
            hourly.put("precipitation_probability", precipitation);

            JSONObject data = new JSONObject();

            data.put("hourly", hourly);
            data.put("interval_hours", 3);
            data.put("source", NAME);

            model.put("data", data);
            model.put("updated", System.currentTimeMillis());

            setStatus(context, "Данные успешно получены");

        } catch (Exception e) {

            try {
                model.put("error", true);
                model.put("message", safeError(e));
            } catch (Exception ignored) {
            }

            setStatus(context, safeError(e));
        }

        return model;
    }
}
