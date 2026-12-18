package com.manager.app.configuracao;

import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.core.annotation.AnnotatedElementUtils;

// módulo desligado em app.modulos.*: o controller marcado com @ModuloAtivo responde 404 (mensagem genérica, sem revelar que o módulo existe)
@Configuration
@RequiredArgsConstructor
public class ModuloAtivoInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private final ConfiguracaoEmpresaProperties configuracao;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod metodo)) return true;
        ModuloAtivo anotacao = AnnotatedElementUtils.findMergedAnnotation(metodo.getMethod(), ModuloAtivo.class);
        if (anotacao == null) anotacao = AnnotatedElementUtils.findMergedAnnotation(metodo.getBeanType(), ModuloAtivo.class);
        if (anotacao != null && !configuracao.getModulos().ativo(anotacao.value())) {
            throw new ObjetoNaoEncontradoException("Recurso não encontrado.");
        }
        return true;
    }
}
