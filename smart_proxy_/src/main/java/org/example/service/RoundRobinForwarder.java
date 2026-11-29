package org.example.service;

import com.sun.net.httpserver.HttpExchange;
import org.example.models.DwResponse;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

public class RoundRobinForwarder implements Forwarder{
    private static final Logger logger = Logger.getLogger(RoundRobinForwarder.class.getName());

    private final List<String> dataWarehouses;
    private final Duration requestTimeout;
    private final AtomicInteger counter = new AtomicInteger(0);
    private final HttpClient client;

    /*
        requestTimeout большой по умолчанию: на Azure F1 нет Always On,
        DW засыпает и холодный старт Spring Boot может занять десятки секунд.
     */
    public RoundRobinForwarder(List<String> dataWarehouses, Duration connectTimeout, Duration requestTimeout){
        this.dataWarehouses = dataWarehouses.stream()
                .map(url -> url.endsWith("/") ? url.substring(0, url.length() - 1) : url)
                .toList();
        this.requestTimeout = requestTimeout;
        this.client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .build();
    }

    private int nextIndex() {
        return Math.floorMod(counter.getAndIncrement(), dataWarehouses.size());
    }

    /*
        Round-robin + failover: если выбранный DW недоступен,
        пробуем следующие по кругу, пока не обойдём все.
     */
    public DwResponse forward(HttpExchange exchange) {
        byte[] body;
        try {
            body = exchange.getRequestBody().readAllBytes();
        } catch (IOException e) {
            return new DwResponse(400, "text/plain", "Can't read request body");
        }

        int start = nextIndex();
        for (int attempt = 0; attempt < dataWarehouses.size(); attempt++) {
            String server = dataWarehouses.get((start + attempt) % dataWarehouses.size());
            try {
                return send(exchange, server, body);
            } catch (IOException e) {
                logger.warning("DW " + server + " недоступен: " + e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return new DwResponse(502, "text/plain", "DW server is not available");
    }

    private DwResponse send(HttpExchange exchange, String server, byte[] body)
            throws IOException, InterruptedException {
        String url = server + exchange.getRequestURI();
        String method = exchange.getRequestMethod();

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(requestTimeout)
                .method(method, body.length == 0
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(body));
        copyHeader(exchange, builder, "Accept");
        copyHeader(exchange, builder, "Content-Type");

        logger.info("Отправляю " + method + " на " + url);
        HttpResponse<byte[]> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());

        return new DwResponse(
                response.statusCode(),
                response.headers().firstValue("Content-Type").orElse(""),
                new String(response.body(), StandardCharsets.UTF_8));
    }

    private void copyHeader(HttpExchange exchange, HttpRequest.Builder builder, String name) {
        String value = exchange.getRequestHeaders().getFirst(name);
        if (value != null) {
            builder.header(name, value);
        }
    }
}