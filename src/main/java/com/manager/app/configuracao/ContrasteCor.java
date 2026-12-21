package com.manager.app.configuracao;

import java.util.Locale;

// contraste WCAG entre duas cores #rrggbb; mesma fórmula do frontend (src/lib/cor.ts: canalLinear, luminância e razão)
public final class ContrasteCor {

    /** Razão mínima para texto normal (WCAG AA). */
    public static final double MINIMO = 4.5;

    private ContrasteCor() {
    }

    public static double razao(String corA, String corB) {
        double la = luminancia(corA);
        double lb = luminancia(corB);
        double maior = Math.max(la, lb);
        double menor = Math.min(la, lb);
        return (maior + 0.05) / (menor + 0.05);
    }

    private static double luminancia(String hex) {
        String h = hex.trim().toLowerCase(Locale.ROOT).replace("#", "");
        int r = Integer.parseInt(h.substring(0, 2), 16);
        int g = Integer.parseInt(h.substring(2, 4), 16);
        int b = Integer.parseInt(h.substring(4, 6), 16);
        return 0.2126 * canal(r) + 0.7152 * canal(g) + 0.0722 * canal(b);
    }

    private static double canal(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
