package com.manager.app.security;

import com.manager.app.usuario.Permissao;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

// varredura: toda leitura (GET) exige permissão; só ficam abertas as da lista abaixo. O ADMIN alcança todas
class LeiturasProtegidasTest {

    // o próprio usuário (me) e a identidade pública da instalação
    private static final Set<String> ABERTAS = Set.of("AuthController.me", "ConfiguracaoEmpresaController.obter", "ConfiguracaoEmpresaController.logo",
            "ConfiguracaoEmpresaController.icone", "ConfiguracaoEmpresaController.favicon");
    private static final Pattern AUTORIDADE = Pattern.compile("'([A-Z_]+)'");

    private static List<Method> leituras() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Method> lista = new ArrayList<>();
        for (var b : scanner.findCandidateComponents("com.manager.app")) {
            // só os controllers do sistema (os de teste ficam em test-classes)
            var origem = Class.forName(b.getBeanClassName()).getProtectionDomain().getCodeSource().getLocation().toString();
            if (origem.contains("test-classes")) continue;
            for (Method m : Class.forName(b.getBeanClassName()).getDeclaredMethods()) {
                if (AnnotatedElementUtils.hasAnnotation(m, GetMapping.class)) lista.add(m);
            }
        }
        return lista;
    }

    private static String regra(Method m) {
        PreAuthorize p = m.getAnnotation(PreAuthorize.class);
        if (p == null) p = m.getDeclaringClass().getAnnotation(PreAuthorize.class);
        return p == null ? null : p.value();
    }

    @Test
    void nenhumaLeituraFicaAbertaSemPermissao() throws Exception {
        assertThat(leituras()).hasSizeGreaterThan(80);
        var abertas = leituras().stream().filter(m -> regra(m) == null)
                .map(m -> m.getDeclaringClass().getSimpleName() + "." + m.getName())
                .filter(n -> !ABERTAS.contains(n)).toList();
        assertThat(abertas).isEmpty();
    }

    @Test
    void asRegrasSoUsamPermissoesExistentesEOAdminAlcancaTodas() throws Exception {
        var admin = EnumSet.allOf(Permissao.class);
        admin.remove(Permissao.CONFIGURACAO_SISTEMA_GERENCIAR); // só do super administrador
        for (Method m : leituras()) {
            String r = regra(m);
            if (r == null) continue;
            var nomes = AUTORIDADE.matcher(r).results().map(x -> Permissao.valueOf(x.group(1))).toList(); // nome inexistente estoura aqui
            assertThat(nomes).as(r).isNotEmpty().containsAnyElementsOf(admin);
        }
    }

    @Test
    void cadaListaAbreComAPermissaoDaPropriaTela() {
        assertThat(Leitura.CLIENTES).contains("'CLIENTE_GERENCIAR'", "'CONSIGNACAO_GERENCIAR'", "'PEDIDO_VISUALIZAR'");
        assertThat(Leitura.PEDIDOS).contains("'PEDIDO_VISUALIZAR'").doesNotContain("CLIENTE_GERENCIAR");
        assertThat(Leitura.USUARIOS).isEqualTo("hasAnyAuthority('USUARIO_GERENCIAR')");
        assertThat(Leitura.NOTAS).doesNotContain("CONSIGNACAO", "CLIENTE");
    }
}
