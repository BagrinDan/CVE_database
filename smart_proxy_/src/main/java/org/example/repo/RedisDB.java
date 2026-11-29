package org.example.repo;


import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.JedisClientConfig;
import redis.clients.jedis.JedisPooled;

import java.util.logging.Logger;


public class RedisDB implements CacheDatabase{
    private static final Logger logger = Logger.getLogger(RedisDB.class.getName());

    private final String address;
    private final int port;
    private final String password;
    private final int db;
    private final boolean ssl;

    public RedisDB(String address, int port, String password, int db, boolean ssl) {
        this.address = address;
        this.port = port;
        this.password = password;
        this.db = db;
        this.ssl = ssl;
    }

    public JedisPooled initClient() {
        String host = "localhost";

        if (address != null && address.contains(":")) {
            host = address.split(":")[0];
        } else if (address != null && !address.isEmpty()) {
            host = address;
        }

        // Пароль в лог не пишем — логи App Service видны в портале
        logger.info(String.format("Redis -> %s:%d, db: %d, ssl: %b", host, port, db, ssl));

        JedisClientConfig config = DefaultJedisClientConfig.builder()
                .password((password != null && !password.isEmpty()) ? password : null)
                .database(db)
                .ssl(ssl)
                .build();

        return new JedisPooled(new HostAndPort(host, port), config);
    }

    public JedisPooled connect() {
        JedisPooled client = initClient();
        try {
            String pong = client.ping();
            if (!"PONG".equalsIgnoreCase(pong)) {
                throw new IllegalStateException("Redis ping returned: " + pong);
            }
            return client;
        } catch (RuntimeException e) {
            client.close();      // не оставляем висящий клиент
            throw e;
        }
    }

    // Getters
    public String getAddress() {
        return address;
    }

    public int getPort() {
        return port;
    }
}