package com.manager.app.auth;

import com.manager.app.shared.exception.ItemInvalidoException;

// política mínima de senha (troca obrigatória do ADMIN, troca voluntária e criação do super administrador)
public final class SenhaPolitica {

    public static final int MINIMO = 8;
    public static final int MINIMO_SUPER_ADMIN = 12;

    private SenhaPolitica() {
    }

    public static void validar(String senha, String usuario, int minimo) {
        if (senha == null || senha.length() < minimo) {
            throw new ItemInvalidoException("A nova senha deve ter no mínimo " + minimo + " caracteres.");
        }
        boolean letra = senha.chars().anyMatch(Character::isLetter);
        boolean numero = senha.chars().anyMatch(Character::isDigit);
        if (!letra || !numero) {
            throw new ItemInvalidoException("A nova senha deve conter letras e números.");
        }
        if (usuario != null && senha.equalsIgnoreCase(usuario)) {
            throw new ItemInvalidoException("A nova senha não pode ser igual ao nome de usuário.");
        }
    }

    public static boolean atende(String senha, String usuario, int minimo) {
        try {
            validar(senha, usuario, minimo);
            return true;
        } catch (ItemInvalidoException e) {
            return false;
        }
    }
}
