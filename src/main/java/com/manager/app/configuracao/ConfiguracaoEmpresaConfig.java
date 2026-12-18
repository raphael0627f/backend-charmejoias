package com.manager.app.configuracao;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ConfiguracaoEmpresaProperties.class)
public class ConfiguracaoEmpresaConfig {
}
