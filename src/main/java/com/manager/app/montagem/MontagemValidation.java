package com.manager.app.montagem;

import com.manager.app.consignacao.Consignacao;
import com.manager.app.pedido.CategoriaPedido;
import com.manager.app.pedido.Pedido;
import com.manager.app.pedido.StatusPedido;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoEmUsoException;
import com.manager.app.montagem.dto.MontagemConferenciaDTO;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import java.util.Optional;
import java.util.UUID;

@Component
public class MontagemValidation {

    public static final int MOTIVO_CANCELAMENTO_TAMANHO_MINIMO = 5;

    // só ABERTA e EM_MONTAGEM aceitam alteração; CONCLUIDA e CANCELADA são somente leitura
    public void validarEditavel(MontagemMostruario montagem){
        if (montagem.getStatus() == StatusMontagem.CONCLUIDA || montagem.getStatus() == StatusMontagem.CANCELADA) {
            throw new ItemInvalidoException("A montagem " + montagem.getId() + " está " + montagem.getStatus() + " e não pode ser alterada.");
        }
    }

    // imprime em ABERTA, EM_MONTAGEM e CONCLUIDA, com ou sem consignação vinculada (a data do acerto vem do usuário)
    public void validarEtiqueta(MontagemMostruario montagem){
        if (montagem.getStatus() == StatusMontagem.CANCELADA) {
            throw new ItemInvalidoException("A montagem " + montagem.getId() + " está CANCELADA e não pode ter a etiqueta impressa.");
        }
    }

    // dataAcerto da etiqueta: obrigatória, yyyy-MM-dd; chega como texto para o erro sair no padrão do projeto (menssage)
    public LocalDate validarDataAcertoEtiqueta(String dataAcerto){
        return validarDataAcerto(dataAcerto, "a etiqueta");
    }

    private LocalDate validarDataAcerto(String dataAcerto, String destino){
        if (dataAcerto == null || dataAcerto.isBlank()) {
            throw new ItemInvalidoException("Informe a data do acerto para imprimir " + destino + ".");
        }
        try {
            return LocalDate.parse(dataAcerto.trim());
        } catch (DateTimeParseException e) {
            throw new ItemInvalidoException("Data do acerto inválida: '" + dataAcerto + "'. Informe a data no formato aaaa-mm-dd.");
        }
    }

    // o cliente só troca enquanto a montagem não foi iniciada e não tem nenhum vínculo
    // (pedidos e consignações vinculados precisam ser do cliente da montagem)
    // montagem em andamento = ABERTA ou EM_MONTAGEM; CONCLUIDA e CANCELADA não bloqueiam uma nova
    public static final List<StatusMontagem> STATUS_EM_ANDAMENTO = List.of(StatusMontagem.ABERTA, StatusMontagem.EM_MONTAGEM);

    // um cliente só pode ter uma montagem em andamento; recebe o resultado da consulta (as OUTRAS montagens do cliente)
    public void validarSemMontagemEmAndamento(Optional<MontagemMostruario> existente){
        existente.ifPresent(m -> {
            throw new ItemInvalidoException("O cliente já possui a montagem " + m.getId() + " com status " + m.getStatus()
                    + ". Conclua ou cancele essa montagem antes de criar outra.");
        });
    }

    public void validarTrocaCliente(MontagemMostruario montagem, UUID novoClienteId, Optional<MontagemMostruario> outraDoNovoCliente){
        if (montagem.getCliente().getId().equals(novoClienteId)) return;
        if (montagem.getStatus() != StatusMontagem.ABERTA) {
            throw new ItemInvalidoException("O cliente só pode ser alterado enquanto a montagem está ABERTA. Id: " + montagem.getId());
        }
        if (temVinculos(montagem)) {
            throw new ItemInvalidoException("Remova os pedidos e consignações vinculados antes de trocar o cliente da montagem. Id: " + montagem.getId());
        }
        validarSemMontagemEmAndamento(outraDoNovoCliente);
    }

    public void validarExclusao(MontagemMostruario montagem){
        if (montagem.getStatus() != StatusMontagem.ABERTA) {
            throw new ItemInvalidoException("Só é possível excluir uma montagem ABERTA. Utilize o cancelamento. Id: " + montagem.getId());
        }
        if (temVinculos(montagem)) {
            throw new ObjetoEmUsoException("Não é possível excluir a montagem, pois ela possui pedidos ou consignações vinculados. Id: " + montagem.getId());
        }
    }

    public void validarIniciar(MontagemMostruario montagem){
        if (montagem.getStatus() != StatusMontagem.ABERTA) {
            throw new ItemInvalidoException("Só é possível iniciar uma montagem ABERTA. Status atual: " + montagem.getStatus());
        }
    }

    public void validarConcluir(MontagemMostruario montagem){
        if (montagem.getStatus() != StatusMontagem.EM_MONTAGEM) {
            throw new ItemInvalidoException("Só é possível concluir uma montagem EM_MONTAGEM. Status atual: " + montagem.getStatus());
        }
        validarConsignacaoOuOrdemServico(montagem);
    }

    // a montagem precisa ter ao menos uma consignação OU ao menos um pedido de O.S. (não cancelado). Se só tiver pedidos
    // de O.S., pode ser concluída sem consignação; havendo qualquer pedido que não seja O.S., a consignação é obrigatória
    private void validarConsignacaoOuOrdemServico(MontagemMostruario montagem){
        if (!montagem.getConsignacoes().isEmpty()) return;
        List<Pedido> ativos = montagem.getPedidos().stream()
                .filter(p -> p.getStatus() != StatusPedido.CANCELADO)
                .toList();
        boolean temOrdemServico = ativos.stream().anyMatch(p -> p.getCategoria() == CategoriaPedido.ORDEM_SERVICO);
        boolean temOutroTipo = ativos.stream().anyMatch(p -> p.getCategoria() != CategoriaPedido.ORDEM_SERVICO);
        if (temOutroTipo) {
            throw new ItemInvalidoException("Esta montagem possui pedidos que não são O.S. É necessário vincular ao menos uma consignação para concluí-la.");
        }
        if (!temOrdemServico) {
            throw new ItemInvalidoException("Para concluir a montagem é necessário ao menos uma consignação ou um pedido do tipo O.S.");
        }
    }

    // só conclui com todos os pedidos (não cancelados) separados, sem item avulso pendente de vínculo e com
    // todos os produtos dos pedidos já nas consignações vinculadas
    public void validarConferencia(MontagemConferenciaDTO conferencia){
        if (conferencia.ok()) return;
        List<String> motivos = new ArrayList<>();
        if (!conferencia.pedidosNaoSeparados().isEmpty()) {
            motivos.add("pedidos ainda não separados: " + conferencia.pedidosNaoSeparados().stream()
                    .map(p -> String.valueOf(p.pedidoId())).collect(Collectors.joining(", ")));
        }
        if (!conferencia.avulsosSemVinculo().isEmpty()) {
            motivos.add("itens avulsos sem produto vinculado nos pedidos: " + conferencia.avulsosSemVinculo().stream()
                    .map(a -> String.valueOf(a.pedidoId())).distinct().collect(Collectors.joining(", ")));
        }
        if (!conferencia.instrucoesPendentes().isEmpty()) {
            motivos.add("instruções ainda não marcadas como feitas: " + String.join(", ", conferencia.instrucoesPendentes()));
        }
        if (!conferencia.pedidosAlterados().isEmpty()) {
            motivos.add("produtos do(s) pedido(s) " + conferencia.pedidosAlterados().stream().map(String::valueOf).collect(Collectors.joining(", "))
                    + " foram alterados após a inclusão; corrija na conferência");
        }
        List<String> faltantes = conferencia.produtos().stream()
                .filter(l -> l.faltando() > 0)
                .map(l -> l.nome() + " (faltam " + l.faltando() + ")")
                .toList();
        if (!faltantes.isEmpty()) {
            motivos.add("produtos dos pedidos que não estão nas consignações: " + String.join(", ", faltantes));
        }
        throw new ItemInvalidoException("Não é possível concluir a montagem: " + String.join("; ", motivos));
    }

    public void validarCancelar(MontagemMostruario montagem, String motivo){
        if (motivo == null || motivo.trim().length() < MOTIVO_CANCELAMENTO_TAMANHO_MINIMO) {
            throw new ItemInvalidoException("O motivo do cancelamento deve ter ao menos " + MOTIVO_CANCELAMENTO_TAMANHO_MINIMO + " caracteres.");
        }
        if (montagem.getStatus() != StatusMontagem.ABERTA && montagem.getStatus() != StatusMontagem.EM_MONTAGEM) {
            throw new ItemInvalidoException("Só é possível cancelar uma montagem ABERTA ou EM_MONTAGEM. Status atual: " + montagem.getStatus());
        }
    }

    // item (consignação/pedido) a vincular: do mesmo cliente da montagem e ainda livre
    public void validarVinculoConsignacao(MontagemMostruario montagem, Consignacao consignacao, Optional<MontagemMostruario> vinculoAtual){
        validarEditavel(montagem);
        com.manager.app.consignacao.ConsignacaoValidation.exigirNaoCancelada(consignacao);
        if (consignacao.getCliente() == null || !consignacao.getCliente().getId().equals(montagem.getCliente().getId())) {
            throw new ItemInvalidoException("A consignação " + consignacao.getId() + " não pertence ao cliente da montagem.");
        }
        validarSemOutraMontagem(montagem, "Consignação " + consignacao.getId(), vinculoAtual);
    }

    public void validarVinculoPedido(MontagemMostruario montagem, Pedido pedido, Optional<MontagemMostruario> vinculoAtual){
        validarEditavel(montagem);
        // pedido sem cliente pode ser vinculado: recebe o cliente (e a data de entrega) da montagem ao concluí-la
        if (pedido.getCliente() != null && !pedido.getCliente().getId().equals(montagem.getCliente().getId())) {
            throw new ItemInvalidoException("O pedido " + pedido.getId() + " não pertence ao cliente da montagem.");
        }
        if (pedido.getStatus() == StatusPedido.CANCELADO) {
            throw new ItemInvalidoException("O pedido " + pedido.getId() + " está cancelado e não pode ser vinculado à montagem.");
        }
        validarSemOutraMontagem(montagem, "Pedido " + pedido.getId(), vinculoAtual);
    }

    private void validarSemOutraMontagem(MontagemMostruario montagem, String item, Optional<MontagemMostruario> vinculoAtual){
        vinculoAtual.ifPresent(outra -> {
            if (outra.getId().equals(montagem.getId())) {
                throw new ItemInvalidoException(item + " já está vinculado(a) a esta montagem.");
            }
            throw new ObjetoEmUsoException(item + " já está vinculado(a) à montagem " + outra.getId());
        });
    }

    private boolean temVinculos(MontagemMostruario montagem){
        return !montagem.getConsignacoes().isEmpty() || !montagem.getPedidos().isEmpty();
    }
}
