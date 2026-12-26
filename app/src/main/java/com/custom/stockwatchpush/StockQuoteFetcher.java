package com.custom.stockwatchpush;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class StockQuoteFetcher {

    public static class QuoteMessage {
        public final String title;
        public final String body;

        public QuoteMessage(String title, String body) {
            this.title = title;
            this.body = body;
        }
    }

    public static boolean isTradingTime() {
        Calendar cal = Calendar.getInstance();
        int dow = cal.get(Calendar.DAY_OF_WEEK);
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) {
            return false;
        }
        int hm = cal.get(Calendar.HOUR_OF_DAY) * 100 + cal.get(Calendar.MINUTE);
        return (hm >= 925 && hm <= 1132) || (hm >= 1300 && hm <= 1502);
    }

    public static Map<String, String> parseWatchlist(String rawText) {
        Map<String, String> map = new LinkedHashMap<>();
        if (rawText == null) return map;
        String[] lines = rawText.split("\r?\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            if (trimmed.contains("=")) {
                String[] parts = trimmed.split("=", 2);
                String code = parts[0].trim().toLowerCase(Locale.ROOT);
                String name = parts[1].trim();
                if (!code.isEmpty()) {
                    map.put(code, name.isEmpty() ? code : name);
                }
            } else {
                String code = trimmed.toLowerCase(Locale.ROOT);
                map.put(code, code);
            }
        }
        return map;
    }

    public static QuoteMessage fetch(Map<String, String> watchlist, double alertThreshold) throws Exception {
        if (watchlist.isEmpty()) {
            throw new IllegalArgumentException("自选股列表为空");
        }

        StringBuilder codeParam = new StringBuilder();
        for (String code : watchlist.keySet()) {
            if (codeParam.length() > 0) codeParam.append(",");
            codeParam.append(code);
        }

        URL url = new URL("https://qt.gtimg.cn/q=" + codeParam);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(6000);
        conn.setReadTimeout(6000);
        conn.setRequestMethod("GET");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0");

        StringBuilder response = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), Charset.forName("GBK")))) {
            String line;
            while ((line = reader.readLine()) != null) {
                response.append(line).append("\n");
            }
        } finally {
            conn.disconnect();
        }

        String timeStr = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        String title = timeStr + " 自选行情";
        List<String> rows = new ArrayList<>();

        for (String line : response.toString().split("\n")) {
            int eqIdx = line.indexOf("=\"");
            if (eqIdx < 0) continue;
            String code = line.substring(0, eqIdx).replace("v_", "").trim().toLowerCase(Locale.ROOT);
            int endIdx = line.lastIndexOf("\"");
            if (endIdx <= eqIdx + 2) continue;

            String payload = line.substring(eqIdx + 2, endIdx);
            String[] fields = payload.split("~");
            if (fields.length <= 32 || fields[3].isEmpty() || fields[32].isEmpty()) continue;

            double price = Double.parseDouble(fields[3]);
            double pct = Double.parseDouble(fields[32]);
            String sign = pct > 0 ? "+" : "";
            String shortName = watchlist.containsKey(code) ? watchlist.get(code) : fields[1];

            if ("sh000001".equals(code)) {
                title = String.format(Locale.US, "%s | 沪 %s%.2f%%", timeStr, sign, pct);
                continue;
            }

            String flag = Math.abs(pct) >= alertThreshold ? " [!]" : "";
            rows.add(String.format(Locale.US, "%s %.2f %s%.2f%%%s", shortName, price, sign, pct, flag));
        }

        if (rows.isEmpty()) {
            rows.add("未获取到有效行情，请检查股票代码");
        }
        return new QuoteMessage(title, String.join("\n", rows));
    }
}
