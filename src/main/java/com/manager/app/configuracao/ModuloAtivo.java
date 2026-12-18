package com.manager.app.configuracao;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

// marca um controller (ou método) como parte de um módulo opcional: com o módulo desligado em app.modulos.*, as rotas respondem 404
// como se não existissem (ver ModuloAtivoInterceptor)
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface ModuloAtivo {
    Modulo value();
}
