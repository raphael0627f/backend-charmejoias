package com.manager.app.produto;

import com.manager.app.shared.TipoItem;
import com.manager.app.shared.exception.ItemInvalidoException;

// O tipo do documento (TipoItem) decide a classe esperada dos produtos dos itens:
// tipo JOIA exige produto de classe JOIA; tipo PRODUTO exige produto de classe PRODUTO.
public final class ClasseDoItem {

    private ClasseDoItem() {
    }

    public static ClasseProduto esperadaPara(TipoItem tipo) {
        return tipo == TipoItem.JOIA ? ClasseProduto.JOIA : ClasseProduto.PRODUTO;
    }

    // documento com artigo, ex.: "uma consignação", "um pedido"
    public static void validar(TipoItem tipo, Produto produto, String documentoComArtigo) {
        if (produto == null) return;
        ClasseProduto classe = produto.getClasse() == null ? ClasseProduto.PRODUTO : produto.getClasse();
        if (classe != esperadaPara(tipo)) {
            throw new ItemInvalidoException("O produto " + produto.getSku() + " é da classe " + classe
                    + " e não pode ser usado em " + documentoComArtigo + " do tipo " + (tipo == null ? TipoItem.PRODUTO : tipo) + ".");
        }
    }
}
