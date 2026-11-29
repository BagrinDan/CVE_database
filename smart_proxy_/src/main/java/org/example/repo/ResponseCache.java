package org.example.repo;

import org.example.models.DwResponse;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.resps.ScanResult;

import java.util.Map;


/*
    Кэш GET-ответов. Все ключи с префиксом "cache:",
    чтобы жить в одной Redis-базе с "client:*" (облачные Redis обычно дают только db 0).
 */
public class ResponseCache {
    private static final String PREFIX = "cache:";

    private final JedisPooled redis;
    private final long ttlSeconds;

    public ResponseCache(JedisPooled redis, long ttlSeconds) {
        this.redis = redis;
        this.ttlSeconds = ttlSeconds;
    }

    public DwResponse get(String key){
        Map<String, String> data = redis.hgetAll(PREFIX + key);

        if(data.isEmpty()){
            return null;
        }

        return new DwResponse(
                Integer.parseInt(data.get("status")),
                data.get("contentType"),
                data.get("body"));
    }

    public void put(String key, DwResponse response){
        String contentType = response.contentType() == null ? "" : response.contentType();
        redis.hset(PREFIX + key, Map.of(
                "status", String.valueOf(response.status()),
                "contentType", contentType,
                "body", response.body()));
        redis.expire(PREFIX + key, ttlSeconds);
    }

    /*
        Удаляем только ключи кэша, а не всю базу (раньше был flushDB)
     */
    public void clear() {
        ScanParams params = new ScanParams().match(PREFIX + "*").count(500);
        String cursor = ScanParams.SCAN_POINTER_START;
        do {
            ScanResult<String> page = redis.scan(cursor, params);
            if (!page.getResult().isEmpty()) {
                redis.del(page.getResult().toArray(new String[0]));
            }
            cursor = page.getCursor();
        } while (!ScanParams.SCAN_POINTER_START.equals(cursor));
    }
}