package com.manager.app.configuracao;

import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.StandardEnvironment;

// configuração padrão da instalação, lida do application.properties de verdade (placeholders resolvidos), para os testes dos serviços que a usam
public final class ConfiguracaoTestes {

    private ConfiguracaoTestes() {
    }

    public static ConfiguracaoEmpresaProperties padrao() {
        StandardEnvironment ambiente = new StandardEnvironment();
        ConfigDataEnvironmentPostProcessor.applyTo(ambiente);
        return Binder.get(ambiente).bind("app", ConfiguracaoEmpresaProperties.class).get();
    }
}
