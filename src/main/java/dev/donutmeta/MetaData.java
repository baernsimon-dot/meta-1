package dev.donutmeta;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class MetaData {
    /** unit = Median pro Stück, trend = Änderung in % (NaN = zu wenig Daten) */
    public record Entry(String id, int sales, long units, double volume, double unit, double trend) { }
    public record Order(double price, long time) { }
    private record Sale(double unit, int count, double total, long time) { }

    private static final int PAGES = 10;
    private static final Path KEY_FILE = FabricLoader.getInstance().getConfigDir().resolve("donutmeta.key");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final Map<String, Order> ORDERS = new ConcurrentHashMap<>();
    private static volatile String key = "";
    private static volatile boolean loading;
    private static long lastLoad;
    public static volatile List<Entry> entries = List.of();
    public static volatile String status = "Noch keine Daten";

    static void loadKey() {
        try { if (Files.exists(KEY_FILE)) key = Files.readString(KEY_FILE).trim(); }
        catch (Exception e) { status = "Key-Datei nicht lesbar"; }
    }

    static void saveKey(String k) {
        key = k.trim();
        lastLoad = 0;
        try { Files.writeString(KEY_FILE, key); }
        catch (Exception e) { status = "Key konnte nicht gespeichert werden"; }
    }

    static void addOrder(String id, double price) {
        long now = System.currentTimeMillis();
        ORDERS.merge(id, new Order(price, now), (a, b) ->
                now - a.time() > 600_000 || b.price() >= a.price() ? b : a);
    }

    /** Höchste gesehene Order der letzten 10 Minuten, sonst null */
    static Order order(String id) {
        Order o = ORDERS.get(id);
        return o == null || System.currentTimeMillis() - o.time() > 600_000 ? null : o;
    }

    static void refresh(boolean force) {
        if (key.isEmpty()) { status = "Kein Key: ingame /api, dann /metakey <key>"; return; }
        if (loading || (!force && System.currentTimeMillis() - lastLoad < 60_000)) return;
        loading = true;
        status = "Lade...";
        CompletableFuture.runAsync(() -> {
            try {
                Map<String, List<Sale>> sales = new HashMap<>();
                int total = 0;
                for (int page = 1; page <= PAGES; page++) {
                    HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.donutsmp.net/v1/auction/transactions/" + page))
                            .header("Authorization", "Bearer " + key).timeout(Duration.ofSeconds(15)).build();
                    HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                    if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode() + " (Key prüfen)");
                    for (JsonElement el : JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("result")) {
                        JsonObject o = el.getAsJsonObject();
                        JsonObject item = o.getAsJsonObject("item");
                        int count = Math.max(1, item.get("count").getAsInt());
                        double price = o.get("price").getAsDouble();
                        sales.computeIfAbsent(item.get("id").getAsString(), x -> new ArrayList<>())
                                .add(new Sale(price / count, count, price, o.get("unixMillisDateSold").getAsLong()));
                        total++;
                    }
                }
                List<Entry> out = new ArrayList<>();
                sales.forEach((id, list) -> {
                    list.sort(Comparator.comparingLong(Sale::time));
                    int half = list.size() / 2;
                    double trend = list.size() < 6 ? Double.NaN
                            : (median(list.subList(half, list.size())) / Math.max(median(list.subList(0, half)), 0.01) - 1) * 100;
                    out.add(new Entry(id, list.size(), list.stream().mapToLong(Sale::count).sum(),
                            list.stream().mapToDouble(Sale::total).sum(), median(list), trend));
                });
                entries = List.copyOf(out);
                lastLoad = System.currentTimeMillis();
                status = total + " Verkäufe ausgewertet";
            } catch (Exception e) {
                status = "Fehler: " + e.getMessage();
            } finally {
                loading = false;
            }
        });
    }

    private static double median(List<Sale> list) {
        double[] v = list.stream().mapToDouble(Sale::unit).sorted().toArray();
        return (v[(v.length - 1) / 2] + v[v.length / 2]) / 2;
    }
}
