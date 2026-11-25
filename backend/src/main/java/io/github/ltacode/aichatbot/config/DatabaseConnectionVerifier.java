package io.github.ltacode.aichatbot.config;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

import javax.sql.DataSource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Profile({"local", "test"})
public class DatabaseConnectionVerifier implements BeanFactoryPostProcessor, EnvironmentAware, SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConnectionVerifier.class);

    private ObjectProvider<DataSource> dataSource;
    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        dataSource = beanFactory.getBeanProvider(DataSource.class);
        // JPA now borrows connections before singleton completion. Validate external
        // credentials/URL before any DataSource consumer, without creating that pool.
        databaseName(required("DB_URL"));
        required("DB_USERNAME");
        required("DB_PASSWORD");
    }

    @Override
    public void afterSingletonsInstantiated() {
        String url = required("DB_URL");
        String username = required("DB_USERNAME");
        required("DB_PASSWORD");
        String expectedDatabase = databaseName(url);

        try (Connection connection = dataSource.getObject().getConnection();
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(5);
            try (ResultSet result = statement.executeQuery("SELECT 1, current_database(), current_user")) {
                if (!result.next() || result.getInt(1) != 1
                        || !"PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())
                        || !expectedDatabase.equals(result.getString(2))
                        || !username.equals(result.getString(3))) {
                    throw new IllegalStateException("Unexpected PostgreSQL connection identity");
                }
                log.info("PostgreSQL verified: result={}, database={}, role={}",
                        result.getInt(1), result.getString(2), result.getString(3));
            }
        } catch (SQLException failure) {
            // Do not propagate driver messages/connection properties into startup evidence.
            throw new IllegalStateException("PostgreSQL connection verification failed; SQLSTATE="
                    + failure.getSQLState());
        }
    }

    private String required(String name) {
        String value = environment.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " must be supplied and nonblank");
        }
        return value;
    }

    private String databaseName(String url) {
        try {
            if (!url.startsWith("jdbc:postgresql://")) {
                throw new IllegalArgumentException();
            }
            URI address = URI.create(url.substring("jdbc:".length()));
            if (address.getHost() == null || address.getUserInfo() != null
                    || address.getPath() == null || address.getPath().length() < 2) {
                throw new IllegalArgumentException();
            }
            if (address.getRawQuery() != null) {
                for (String parameter : address.getRawQuery().split("&")) {
                    String key = URLDecoder.decode(parameter.split("=", 2)[0], StandardCharsets.UTF_8)
                            .toLowerCase(Locale.ROOT);
                    if (key.equals("user") || key.equals("username") || key.equals("password")) {
                        throw new IllegalArgumentException();
                    }
                }
            }
            return address.getPath().substring(1);
        } catch (IllegalArgumentException failure) {
            throw new IllegalStateException("DB_URL must be a PostgreSQL host/database JDBC URL without credentials");
        }
    }
}
