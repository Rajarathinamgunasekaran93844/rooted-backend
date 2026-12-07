package com.rooted.rooted_backend.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.util.StringUtils;

/** Configures the application directly from a Neon Console connection URI. */
@Configuration(proxyBeanMethods = false)
@Conditional(NeonDatabaseConfiguration.NeonConnectionConfigured.class)
public class NeonDatabaseConfiguration {

    @Bean(destroyMethod = "close")
    public HikariDataSource neonDataSource(Environment environment) {
        String connectionString = StringUtils.hasText(environment.getProperty("NEON_DATABASE_URL"))
                ? environment.getProperty("NEON_DATABASE_URL")
                : environment.getProperty("DATABASE_URL");
        NeonConnection connection = NeonConnection.parse(connectionString, environment);

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("rooted-neon-pool");
        hikari.setDriverClassName("org.postgresql.Driver");
        hikari.setJdbcUrl(connection.jdbcUrl());
        hikari.setUsername(connection.username());
        hikari.setPassword(connection.password());
        hikari.addDataSourceProperty("sslmode", "verify-full");
        hikari.addDataSourceProperty("sslfactory", "org.postgresql.ssl.DefaultJavaSSLFactory");
        hikari.addDataSourceProperty("channelBinding", "require");
        return new HikariDataSource(hikari);
    }

    /** Matches Neon URI/JDBC URLs in either supported URL variable. */
    public static final class NeonConnectionConfigured implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            String neonUrl = context.getEnvironment().getProperty("NEON_DATABASE_URL");
            if (StringUtils.hasText(neonUrl)) {
                return true;
            }

            String databaseUrl = context.getEnvironment().getProperty("DATABASE_URL");
            return isNeonConnectionUrl(databaseUrl);
        }
    }

    private record NeonConnection(String jdbcUrl, String username, String password) {

        private static NeonConnection parse(String connectionString, Environment environment) {
            try {
                String trimmed = connectionString.trim();
                boolean jdbcSnippet = trimmed.regionMatches(true, 0, "jdbc:postgresql://", 0,
                        "jdbc:postgresql://".length());
                URI uri = URI.create(jdbcSnippet ? trimmed.substring("jdbc:".length()) : trimmed);
                String scheme = uri.getScheme();
                if (!"postgres".equalsIgnoreCase(scheme) && !"postgresql".equalsIgnoreCase(scheme)) {
                    throw invalidConnectionString();
                }

                String host = uri.getHost();
                String rawPath = uri.getRawPath();
                String rawUserInfo = uri.getRawUserInfo();
                if (!StringUtils.hasText(host)
                        || !StringUtils.hasText(rawPath)
                        || rawPath.length() < 2
                        || rawPath.substring(1).contains("/")) {
                    throw invalidConnectionString();
                }

                int port = uri.getPort() == -1 ? 5432 : uri.getPort();
                if (port < 1 || port > 65535) {
                    throw invalidConnectionString();
                }

                Map<String, String> parameters = parseQuery(uri.getRawQuery());
                String username = null;
                String password = null;
                if (StringUtils.hasText(rawUserInfo)) {
                    int credentialSeparator = rawUserInfo.indexOf(':');
                    username = decodeComponent(credentialSeparator < 0
                            ? rawUserInfo
                            : rawUserInfo.substring(0, credentialSeparator));
                    if (credentialSeparator >= 0) {
                        password = decodeComponent(rawUserInfo.substring(credentialSeparator + 1));
                    }
                }
                if (!StringUtils.hasText(username)) {
                    username = parameters.get("user");
                }
                if (!StringUtils.hasText(username)) {
                    username = environment.getProperty("DATABASE_USERNAME");
                }
                if (!StringUtils.hasText(password)) {
                    password = parameters.get("password");
                }
                if (!StringUtils.hasText(password)) {
                    password = environment.getProperty("DATABASE_PASSWORD");
                }
                if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
                    throw invalidConnectionString();
                }

                String jdbcHost = host.contains(":") ? "[" + host + "]" : host;
                String jdbcUrl = "jdbc:postgresql://" + jdbcHost + ":" + port + rawPath;
                return new NeonConnection(jdbcUrl, username, password);
            } catch (IllegalArgumentException exception) {
                throw invalidConnectionString();
            }
        }

        private static String decodeComponent(String value) {
            // URLDecoder treats '+' as a space; in URI user-info it is a literal plus.
            return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
        }

        private static Map<String, String> parseQuery(String rawQuery) {
            Map<String, String> parameters = new HashMap<>();
            if (!StringUtils.hasText(rawQuery)) {
                return parameters;
            }
            for (String pair : rawQuery.split("&")) {
                int separator = pair.indexOf('=');
                if (separator <= 0) {
                    continue;
                }
                String name = URLDecoder.decode(pair.substring(0, separator), StandardCharsets.UTF_8)
                        .toLowerCase(java.util.Locale.ROOT);
                String value = URLDecoder.decode(pair.substring(separator + 1), StandardCharsets.UTF_8);
                parameters.put(name, value);
            }
            return parameters;
        }

        private static IllegalArgumentException invalidConnectionString() {
            return new IllegalArgumentException(
                    "Invalid Neon connection URL. Use the full Neon postgres://, postgresql://, or Java JDBC URL.");
        }
    }

    private static boolean isNeonConnectionUrl(String value) {
        if (value == null) {
            return false;
        }
        return value.startsWith("postgres://")
                || value.startsWith("postgresql://")
                || value.regionMatches(true, 0, "jdbc:postgresql://", 0, "jdbc:postgresql://".length());
    }
}
