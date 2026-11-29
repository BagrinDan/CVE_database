package org.example.controller;


import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.cdimascio.dotenv.Dotenv;
import org.example.repo.CacheDatabase;
import org.example.repo.RedisDB;
import org.example.models.DwResponse;
import org.example.repo.ResponseCache;
import org.example.service.Forwarder;
import org.example.service.RoundRobinForwarder;
import redis.clients.jedis.JedisPooled;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;



public class SmartProxy implements Proxy {
    private static final Logger logger = Logger.getLogger(SmartProxy.class.getName());

    private final Dotenv dotenv;
    private final Forwarder forwarder;

    public SmartProxy(){
        // Init dotenv
        // .env нужен только локально. На Azure переменные приходят из App Settings
        // (dotenv-java читает и системные переменные окружения).
        dotenv = Dotenv.configure().filename(".env").ignoreIfMissing().load();

        // Init DW
        List<String> dataWarehouses = Stream.iterate(0, i -> dotenv.get("DW_" + i) != null, i -> i + 1)
                .map(i -> dotenv.get("DW_" + i))
                .toList();

        if (dataWarehouses.isEmpty()) {
            logger.severe("No DW in .env");
            System.exit(1);
        }

        // Init Forwarder
        Duration connectTimeout = Duration.ofSeconds(Long.parseLong(dotenv.get("DW_CONNECT_TIMEOUT_SECONDS", "10")));
        Duration requestTimeout = Duration.ofSeconds(Long.parseLong(dotenv.get("DW_REQUEST_TIMEOUT_SECONDS", "90")));
        this.forwarder = new RoundRobinForwarder(dataWarehouses, connectTimeout, requestTimeout);
    }

    /*
        Main method to start service
    */
    public void run() {
        JedisPooled clientsDb;
        ResponseCache cache;
        try {
            // Одна Redis-база, разделение по префиксам ключей: client:* и cache:*
            clientsDb = redisConfig().connect();
            long ttl = Long.parseLong(dotenv.get("CACHE_TTL_SECONDS", "30"));
            cache = new ResponseCache(clientsDb, ttl);
        } catch (Exception e) {
            logger.severe("Can't connect to Redis: " + e.getMessage());
            System.exit(1);
            return;
        }

        this.initProxyServer(clientsDb, this.forwarder, cache);
    }

    private CacheDatabase redisConfig() {
        return new RedisDB(
                dotenv.get("REDIS_ADDRESS", "localhost"),
                Integer.parseInt(dotenv.get("REDIS_PORT", "6379")),
                dotenv.get("REDIS_PASSWORD", ""),
                Integer.parseInt(dotenv.get("REDIS_DB", "0")),
                Boolean.parseBoolean(dotenv.get("REDIS_SSL", "false")));
    }

    /*
        Init proxy server
     */
    private void initProxyServer(JedisPooled clientsDb, Forwarder forwarder, ResponseCache cache) {
        try {
            // Azure App Service передаёт порт в PORT; локально — SMART_PROXY_PORT
            String port = dotenv.get("PORT", dotenv.get("SMART_PROXY_PORT", "8080"));
            int smartProxyPort = Integer.parseInt(port);
            HttpServer server = HttpServer.create(new InetSocketAddress(smartProxyPort), 0);

            server.createContext("/", exchange -> handleRequest(exchange, clientsDb, forwarder, cache));

            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            logger.info("Smart Proxy запущен на порту :" + smartProxyPort);
            server.start();

        } catch (IOException e) {
            logger.log(Level.SEVERE, "Ошибка запуска HTTP сервера", e);
            System.exit(1);
        }
    }

    private void handleRequest(HttpExchange exchange, JedisPooled clientsDb,
                               Forwarder forwarder, ResponseCache cache) {
        try {
            trackClient(clientsDb, exchange);

            String method = exchange.getRequestMethod();
            String key = cacheKey(exchange);

            DwResponse result = method.equals("GET") ? cache.get(key) : null;
            boolean fromCache = (result != null);

            if (!fromCache) {
                result = forwarder.forward(exchange);
                updateCache(cache, method, key, result);
            }

            exchange.getResponseHeaders().set("X-Cache", fromCache ? "HIT" : "MISS");
            sendToClient(exchange, result);
        } catch (Exception e){
            logger.log(Level.SEVERE, "HandleRequest failed", e);
            sendToClient(exchange, new DwResponse(500, "text/plain", "Proxy error"));
        }
    }

    /*
        Caching client connections
    */
    private void trackClient(JedisPooled clientsDb, HttpExchange exchange) {
        String clientIP = exchange.getRemoteAddress().getAddress().getHostAddress();
        try {
            clientsDb.setex("client:" + clientIP, 300, String.valueOf(System.currentTimeMillis()));
            logger.info("Подключение клиента " + clientIP + " зафиксировано");
        } catch (Exception e) {
            logger.log(Level.WARNING, "Ошибка сохранения клиента " + clientIP, e);
        }
    }

    /*
        Caching Get Request
     */
    private String cacheKey(HttpExchange exchange) {
        String accept = exchange.getRequestHeaders().getFirst("Accept");
        return exchange.getRequestURI() + "|" + accept;
    }

    private void updateCache(ResponseCache cache, String method, String key, DwResponse result) {
        if (method.equals("GET")) {
            if (result.status() == 200) {
                cache.put(key, result);
            }
        } else {
            cache.clear();
        }
    }

    private void sendToClient(HttpExchange exchange, DwResponse response) {
        try (exchange) {
            if (response.contentType() != null && !response.contentType().isEmpty()) {
                exchange.getResponseHeaders().set("Content-Type", response.contentType());
            }
            byte[] body = response.body().getBytes(StandardCharsets.UTF_8);
            if (body.length == 0) {
                exchange.sendResponseHeaders(response.status(), -1);
                return;
            }
            exchange.sendResponseHeaders(response.status(), body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        } catch (IOException e){
            logger.log(Level.WARNING, "sendToClient failed", e);
        }
    }
}