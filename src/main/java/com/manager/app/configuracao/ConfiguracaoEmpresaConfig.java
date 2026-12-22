package com.manager.app.configuracao;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

// O bean ConfiguracaoEmpresaProperties da aplicação é o resolver: recebe os valores de app.* (arquivo) e devolve, nos getters,
// o arquivo mesclado com o que estiver gravado no banco.
@Configuration
public class ConfiguracaoEmpresaConfig {

    @Bean
    @ConfigurationProperties(prefix = "app")
    public ConfiguracaoEmpresaResolver configuracaoEmpresaResolver(ObjectProvider<JdbcTemplate> jdbc) {
        return new ConfiguracaoEmpresaResolver(jdbc.getIfAvailable());
    }
}
