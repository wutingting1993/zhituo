package com.cmbchina.infrastructure.monitor.dao.config;

import com.cmbchina.infrastructure.common.ResponseEnum;
import com.cmbchina.infrastructure.common.exception.BusinessException;
import com.cmbchina.infrastructure.monitor.dao.mapper.ChainStatisticsMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.SkillRuntimeMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.RuntimeRefreshMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorStatisticsMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorTraceMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** 为监控查询注册独立的 ClickHouse Mapper，保留 MySQL 的自动配置。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class MonitorClickHouseConfiguration {
    @Value("${app.monitor.clickhouse-jdbc-url:}")
    private String jdbcUrl;
    @Value("${app.monitor.clickhouse-user:default}")
    private String user;
    @Value("${app.monitor.clickhouse-password:}")
    private String password;

    @Bean
    public MonitorClickHouseSession monitorClickHouseSession() throws IOException {
        return createSession(jdbcUrl);
    }

    /** 集群元数据给出原生协议端口，分片 HTTP 连接沿用配置的协议、端口、库和参数。 */
    public RuntimeRefreshMapper shardMapper(String host) {
        try {
            int offset = jdbcUrl.indexOf("://");
            if (offset < 0) {
                throw new IllegalArgumentException("刷新需要 ClickHouse HTTP 地址");
            }
            URI endpoint = URI.create("http" + jdbcUrl.substring(offset));
            if (endpoint.getHost() == null || endpoint.getUserInfo() != null) {
                throw new IllegalArgumentException("刷新需要单一 ClickHouse HTTP 地址");
            }
            String authority = new URI("http", null, host, endpoint.getPort(), null, null, null).getRawAuthority();
            String url = jdbcUrl.substring(0, offset + 3) + authority + jdbcUrl.substring(offset + 3 + endpoint.getRawAuthority().length());
            return createSession(url).template.getMapper(RuntimeRefreshMapper.class);
        } catch (IOException | URISyntaxException | IllegalArgumentException error) {
            throw new BusinessException(ResponseEnum.MONITOR_UPSTREAM_ERROR, error);
        }
    }

    private MonitorClickHouseSession createSession(String url) throws IOException {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        dataSource.setDriverClassName("com.clickhouse.jdbc.ClickHouseDriver");

        Environment environment = new Environment("monitorClickHouse", new SpringManagedTransactionFactory(), dataSource);
        org.apache.ibatis.session.Configuration configuration = new org.apache.ibatis.session.Configuration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        parseMapper(configuration, "clickhouse/MonitorStatisticsMapper.xml");
        parseMapper(configuration, "clickhouse/ChainStatisticsMapper.xml");
        parseMapper(configuration, "clickhouse/SkillRuntimeMapper.xml");
        parseMapper(configuration, "clickhouse/MonitorTraceMapper.xml");
        parseMapper(configuration, "clickhouse/RuntimeRefreshMapper.xml");
        return new MonitorClickHouseSession(new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(configuration)));
    }

    private void parseMapper(org.apache.ibatis.session.Configuration configuration, String path) throws IOException {
        ClassPathResource mapper = new ClassPathResource(path);
        try (InputStream input = mapper.getInputStream()) {
            new XMLMapperBuilder(input, configuration, mapper.getPath(), configuration.getSqlFragments()).parse();
        }
    }

    @Bean
    public MonitorStatisticsMapper monitorStatisticsMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(MonitorStatisticsMapper.class);
    }

    @Bean
    public RuntimeRefreshMapper runtimeRefreshMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(RuntimeRefreshMapper.class);
    }

    @Bean
    public SkillRuntimeMapper skillRuntimeMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(SkillRuntimeMapper.class);
    }

    @Bean
    public ChainStatisticsMapper chainStatisticsMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(ChainStatisticsMapper.class);
    }

    @Bean
    public MonitorTraceMapper monitorTraceMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(MonitorTraceMapper.class);
    }

    static final class MonitorClickHouseSession {
        private final SqlSessionTemplate template;

        private MonitorClickHouseSession(SqlSessionTemplate template) {
            this.template = template;
        }
    }
}
