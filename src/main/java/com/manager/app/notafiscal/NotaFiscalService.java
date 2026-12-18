package com.manager.app.notafiscal;

import com.manager.app.notafiscal.cfop.CfopRepository;
import com.manager.app.notafiscal.dto.CfopDisponivelDTO;
import com.manager.app.notafiscal.dto.NotaFiscalItemRequestDTO;
import com.manager.app.notafiscal.dto.NotaFiscalPagamentoRequestDTO;
import com.manager.app.notafiscal.dto.NotaFiscalRequestDTO;
import com.manager.app.notafiscal.client.ContoraClient;
import com.manager.app.shared.exception.ItemInvalidoException;
import com.manager.app.shared.exception.ObjetoNaoEncontradoException;
import com.manager.app.shared.ModoBusca;
import com.manager.app.notafiscal.tabela.CfopReferencia;
import com.manager.app.empresa.EmpresaRepository;
import com.manager.app.shared.specification.SpecificationUtils;
import jakarta.persistence.criteria.JoinType;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import com.manager.app.cliente.Cliente;
import com.manager.app.cliente.ClienteService;
import com.manager.app.empresa.Empresa;
import com.manager.app.empresa.EmpresaService;
import com.manager.app.produto.Produto;
import com.manager.app.produto.ProdutoService;
import com.manager.app.transportadora.Transportadora;
import com.manager.app.transportadora.TransportadoraService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotaFiscalService {

    private final NotaFiscalRepository repository;
    private final EmpresaRepository empresaRepository;
    private final EmpresaService empresaService;
    private final ClienteService clienteService;
    private final ProdutoService produtoService;
    private final TransportadoraService transportadoraService;
    private final NotaFiscalValidation validation;
    private final ContoraClient contoraClient;
    private final CfopRepository cfopRepository;
    private final DanfeGeneratorService danfeGeneratorService;
    private final NotaFiscalXmlStorageService xmlStorageService;
    private final NotaFiscalTentativaEnvioService tentativaEnvioService;

    public Page<NotaFiscal> findAll(String busca, ModoBusca modoBusca, StatusNotaFiscal status, LocalDate dataInicio, LocalDate dataFim, Pageable pageable){
        Specification<NotaFiscal> spec = comFiltros(busca, modoBusca, status, dataInicio, dataFim);
        return repository.findAll(spec, pageable);
    }

    // soma o valor total (dos itens) de todas as notas que batem com os mesmos filtros da
    // listagem, sem paginar - usado só pro card de total da listagem (visível apenas pro
    // perfil ADMIN no frontend)
    public java.math.BigDecimal valorTotalFiltrado(String busca, ModoBusca modoBusca, StatusNotaFiscal status, LocalDate dataInicio, LocalDate dataFim){
        Specification<NotaFiscal> spec = comFiltros(busca, modoBusca, status, dataInicio, dataFim);
        List<NotaFiscal> notas = spec == null ? repository.findAll() : repository.findAll(spec);
        return notas.stream()
                .flatMap(nota -> nota.getItens().stream())
                .map(NotaFiscalItem::getValorTotal)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Specification<NotaFiscal> comFiltros(String busca, ModoBusca modoBusca, StatusNotaFiscal status, LocalDate dataInicio, LocalDate dataFim){
        Specification<NotaFiscal> spec = comBusca(busca, modoBusca);

        if (status != null) {
            Specification<NotaFiscal> statusSpec = (root, query, cb) -> cb.equal(root.get("status"), status);
            spec = spec == null ? statusSpec : spec.and(statusSpec);
        }

        if (dataInicio != null) {
            Specification<NotaFiscal> dataInicioSpec = (root, query, cb) ->
                    SpecificationUtils.criadoAPartirDe(cb, root.get("createdAt"), dataInicio);
            spec = spec == null ? dataInicioSpec : spec.and(dataInicioSpec);
        }

        if (dataFim != null) {
            Specification<NotaFiscal> dataFimSpec = (root, query, cb) ->
                    SpecificationUtils.criadoAte(cb, root.get("createdAt"), dataFim);
            spec = spec == null ? dataFimSpec : spec.and(dataFimSpec);
        }

        return spec;
    }

    private Specification<NotaFiscal> comBusca(String busca, ModoBusca modoBusca){
        if (busca == null || busca.isBlank()) return null;
        Long comoNumero = SpecificationUtils.comoLong(busca);
        return (root, query, cb) -> {
            var cliente = root.join("cliente", JoinType.LEFT);
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            predicates.add(SpecificationUtils.likeIgnoreCase(cb, cliente.get("nome"), busca, modoBusca));
            predicates.add(SpecificationUtils.likeIgnoreCase(cb, cliente.get("codigo"), busca, modoBusca));
            if (comoNumero != null) {
                predicates.add(cb.equal(root.get("id"), comoNumero));
                predicates.add(cb.equal(root.get("numero"), comoNumero));
            }
            return cb.or(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    public NotaFiscal findById(Long id){
        return repository.findById(id).orElseThrow(() -> new ObjetoNaoEncontradoException("Nota fiscal não encontrada. Id: " + id));
    }

    public List<CfopDisponivelDTO> cfopsDisponiveis(Long empresaId, UUID clienteId){
        Empresa empresa = empresaService.findById(empresaId);
        Cliente cliente = clienteService.findById(clienteId);

        CfopReferencia.Escopo escopo = CfopReferencia.escopoPara(empresa.getEndereco().getUf(), cliente.getEnderecoPrincipal().getUf());

        return cfopRepository.findByCodigoStartingWithOrderByCodigo(escopo.getPrefixoCfop()).stream()
                .map(cfop -> new CfopDisponivelDTO(cfop.getCodigo(), cfop.getDescricao()))
                .toList();
    }

    @Transactional
    public NotaFiscal create(NotaFiscalRequestDTO request){
        Empresa empresa = empresaRepository.findByIdForUpdate(request.getEmpresaId())
                .orElseThrow(() -> new ObjetoNaoEncontradoException("Empresa não encontrada. Id: " + request.getEmpresaId()));
        Cliente cliente = clienteService.findById(request.getClienteId());

        String ufEmpresa = empresa.getEndereco().getUf();
        String ufCliente = cliente.getEnderecoPrincipal().getUf();

        if (isBlank(empresa.getEndereco().getIbge())) {
            throw new ItemInvalidoException("O endereço da empresa não possui o código IBGE do município, obrigatório para a NFe. Empresa: " + empresa.getId());
        }
        if (isBlank(cliente.getEnderecoPrincipal().getIbge())) {
            throw new ItemInvalidoException("O endereço do cliente não possui o código IBGE do município, obrigatório para a NFe. Cliente: " + cliente.getId());
        }

        NotaFiscal notaFiscal = new NotaFiscal();
        notaFiscal.setEmpresa(empresa);
        notaFiscal.setCliente(cliente);
        notaFiscal.setNaturezaOperacao(request.getNaturezaOperacao());
        notaFiscal.setConsumidorFinal(request.getConsumidorFinal());
        notaFiscal.setIndicadorPresenca(request.getIndicadorPresenca());
        notaFiscal.setAmbiente(request.getAmbiente());
        notaFiscal.setStatus(StatusNotaFiscal.RASCUNHO);
        notaFiscal.setDataSaidaEntrada(request.getDataSaidaEntrada());
        notaFiscal.setTransportadora(resolverTransportadora(request.getTransportadoraId()));
        notaFiscal.setModalidadeFrete(request.getModalidadeFrete());
        notaFiscal.setInformacoesComplementares(request.getInformacoesComplementares());
        notaFiscal.setDescontoTotal(request.getDescontoTotal());

        List<BigDecimal> descontosRateados = request.getDescontoTotal() != null
                ? ratearDesconto(request.getItens(), request.getDescontoTotal())
                : null;

        int indiceItem = 0;
        for (NotaFiscalItemRequestDTO itemRequest : request.getItens()){
            validation.validarCfop(itemRequest.getCfop(), ufEmpresa, ufCliente);

            Produto produto = produtoService.findById(itemRequest.getProdutoId());
            validation.validarClasseDoItem(itemRequest.getClasse(), produto);
            BigDecimal desconto = descontosRateados != null
                    ? descontosRateados.get(indiceItem)
                    : (itemRequest.getDesconto() != null ? itemRequest.getDesconto() : BigDecimal.ZERO);
            BigDecimal valorTotal = itemRequest.getValorUnitario().multiply(itemRequest.getQuantidade()).subtract(desconto);

            NotaFiscalItem item = new NotaFiscalItem();
            item.setProduto(produto);
            item.setQuantidade(itemRequest.getQuantidade());
            item.setValorUnitario(itemRequest.getValorUnitario());
            item.setDesconto(desconto);
            item.setValorTotal(valorTotal);
            item.setCfop(itemRequest.getCfop());

            notaFiscal.adicionarItem(item);
            indiceItem++;
        }

        for (NotaFiscalPagamentoRequestDTO pagamentoRequest : request.getPagamentos()){
            NotaFiscalPagamento pagamento = new NotaFiscalPagamento();
            pagamento.setFormaPagamento(pagamentoRequest.getFormaPagamento());
            pagamento.setValor(pagamentoRequest.getValor());
            notaFiscal.adicionarPagamento(pagamento);
        }

        notaFiscal.setSerie(empresa.getSerieNfe());
        notaFiscal.setNumero(empresa.getProximoNumeroNfe());
        empresa.setProximoNumeroNfe(empresa.getProximoNumeroNfe() + 1);

        return repository.save(notaFiscal);
    }

    @Transactional
    public NotaFiscal update(Long id, NotaFiscalRequestDTO request){
        NotaFiscal notaFiscal = this.findById(id);
        if (notaFiscal.getStatus() != StatusNotaFiscal.RASCUNHO && notaFiscal.getStatus() != StatusNotaFiscal.REJEITADA) {
            throw new ItemInvalidoException("Só é possível atualizar uma nota fiscal em rascunho ou rejeitada. Id: " + id + ", status atual: " + notaFiscal.getStatus());
        }

        // nota rejeitada pela SEFAZ nunca chega a ser autorizada, então não "gasta" a numeração:
        // corrige os dados e volta pra rascunho mantendo a mesma série/número, pronta pra reenviar
        if (notaFiscal.getStatus() == StatusNotaFiscal.REJEITADA) {
            notaFiscal.setStatus(StatusNotaFiscal.RASCUNHO);
            notaFiscal.setMotivoRejeicao(null);
            // limpa o documentId do rascunho rejeitado: se ficasse, um polling de status disparado
            // antes do reenvio consultaria o rascunho antigo na Contora e devolveria pra REJEITADA de novo
            notaFiscal.setContoraDocumentId(null);
        }

        Empresa empresa = empresaService.findById(request.getEmpresaId());
        Cliente cliente = clienteService.findById(request.getClienteId());

        String ufEmpresa = empresa.getEndereco().getUf();
        String ufCliente = cliente.getEnderecoPrincipal().getUf();

        if (isBlank(empresa.getEndereco().getIbge())) {
            throw new ItemInvalidoException("O endereço da empresa não possui o código IBGE do município, obrigatório para a NFe. Empresa: " + empresa.getId());
        }
        if (isBlank(cliente.getEnderecoPrincipal().getIbge())) {
            throw new ItemInvalidoException("O endereço do cliente não possui o código IBGE do município, obrigatório para a NFe. Cliente: " + cliente.getId());
        }

        notaFiscal.setEmpresa(empresa);
        notaFiscal.setCliente(cliente);
        notaFiscal.setNaturezaOperacao(request.getNaturezaOperacao());
        notaFiscal.setConsumidorFinal(request.getConsumidorFinal());
        notaFiscal.setIndicadorPresenca(request.getIndicadorPresenca());
        notaFiscal.setAmbiente(request.getAmbiente());
        notaFiscal.setDataSaidaEntrada(request.getDataSaidaEntrada());
        notaFiscal.setTransportadora(resolverTransportadora(request.getTransportadoraId()));
        notaFiscal.setModalidadeFrete(request.getModalidadeFrete());
        notaFiscal.setInformacoesComplementares(request.getInformacoesComplementares());
        notaFiscal.setDescontoTotal(request.getDescontoTotal());

        new ArrayList<>(notaFiscal.getItens()).forEach(notaFiscal::removerItem);
        new ArrayList<>(notaFiscal.getPagamentos()).forEach(notaFiscal::removerPagamento);

        List<BigDecimal> descontosRateados = request.getDescontoTotal() != null
                ? ratearDesconto(request.getItens(), request.getDescontoTotal())
                : null;

        int indiceItem = 0;
        for (NotaFiscalItemRequestDTO itemRequest : request.getItens()){
            validation.validarCfop(itemRequest.getCfop(), ufEmpresa, ufCliente);

            Produto produto = produtoService.findById(itemRequest.getProdutoId());
            validation.validarClasseDoItem(itemRequest.getClasse(), produto);
            BigDecimal desconto = descontosRateados != null
                    ? descontosRateados.get(indiceItem)
                    : (itemRequest.getDesconto() != null ? itemRequest.getDesconto() : BigDecimal.ZERO);
            BigDecimal valorTotal = itemRequest.getValorUnitario().multiply(itemRequest.getQuantidade()).subtract(desconto);

            NotaFiscalItem item = new NotaFiscalItem();
            item.setProduto(produto);
            item.setQuantidade(itemRequest.getQuantidade());
            item.setValorUnitario(itemRequest.getValorUnitario());
            item.setDesconto(desconto);
            item.setValorTotal(valorTotal);
            item.setCfop(itemRequest.getCfop());

            notaFiscal.adicionarItem(item);
            indiceItem++;
        }

        for (NotaFiscalPagamentoRequestDTO pagamentoRequest : request.getPagamentos()){
            NotaFiscalPagamento pagamento = new NotaFiscalPagamento();
            pagamento.setFormaPagamento(pagamentoRequest.getFormaPagamento());
            pagamento.setValor(pagamentoRequest.getValor());
            notaFiscal.adicionarPagamento(pagamento);
        }

        return notaFiscal;
    }

    @Transactional
    public NotaFiscal emitir(Long id){
        // status ENVIADA + incremento da tentativa são commitados numa transação própria
        // (REQUIRES_NEW), antes de chamar a Contora - isso evita que um rollback desta transação
        // (se a chamada à Contora falhar no meio do caminho) desfaça o incremento e faça uma
        // próxima tentativa reusar a mesma Idempotency-Key com um payload diferente (409 na Contora).
        // também serve de lock: iniciarNovaTentativa só avança se o status ainda for RASCUNHO,
        // evitando que dois cliques/retries simultâneos criem dois rascunhos na Contora
        int tentativa = tentativaEnvioService.iniciarNovaTentativa(id);

        try {
            // leitura SEM lock de propósito: um FOR UPDATE aqui ficaria preso até o fim desta
            // transação, e o reverterParaRascunho (REQUIRES_NEW, outra conexão) abaixo precisaria
            // do lock da mesma linha pra devolver a nota a RASCUNHO -> a requisição travava pra
            // sempre quando a Contora falhava e a nota ficava ENVIADA sem contoraDocumentId.
            // O lock de verdade (contra envio duplicado) é o iniciarNovaTentativa acima
            NotaFiscal notaFiscal = repository.findById(id)
                    .orElseThrow(() -> new ObjetoNaoEncontradoException("Nota fiscal não encontrada. Id: " + id));

            String contoraCompanyId = notaFiscal.getEmpresa().getContoraCompanyId();
            String documentId = contoraClient.criarRascunhoNfe(notaFiscal);
            notaFiscal.setContoraDocumentId(documentId);

            contoraClient.buildRascunho(contoraCompanyId, documentId, id, tentativa);
            contoraClient.autorizarRascunho(contoraCompanyId, documentId, id, tentativa);

            return notaFiscal;
        } catch (RuntimeException e) {
            // devolve a nota pra RASCUNHO (em transação própria, já que esta vai dar rollback)
            // pra permitir reenvio - o numeroTentativaEnvio já commitado garante chave nova
            tentativaEnvioService.reverterParaRascunho(id);
            throw e;
        }
    }

    @Transactional
    public NotaFiscal atualizarStatus(Long id){
        NotaFiscal notaFiscal = this.findById(id);
        if (notaFiscal.getContoraDocumentId() == null) {
            throw new ItemInvalidoException("A nota fiscal ainda não foi enviada à Contora. Id: " + id);
        }

        Map<String, Object> dados = contoraClient.consultarStatus(notaFiscal.getEmpresa().getContoraCompanyId(), notaFiscal.getContoraDocumentId());
        aplicarAtualizacaoStatusPolling(notaFiscal, dados);
        return notaFiscal;
    }

    @Transactional
    public NotaFiscal cancelar(Long id, String motivo){
        NotaFiscal notaFiscal = this.findById(id);
        if (notaFiscal.getStatus() != StatusNotaFiscal.AUTORIZADA) {
            throw new ItemInvalidoException("Só é possível cancelar uma nota autorizada. Id: " + id + ", status atual: " + notaFiscal.getStatus());
        }
        if (motivo == null || motivo.trim().length() < 15) {
            throw new ItemInvalidoException("O motivo do cancelamento deve ter ao menos 15 caracteres.");
        }

        contoraClient.cancelar(notaFiscal.getEmpresa().getContoraCompanyId(), notaFiscal.getContoraDocumentId(), motivo);
        notaFiscal.setStatus(StatusNotaFiscal.CANCELAMENTO_SOLICITADO);
        notaFiscal.setMotivoRejeicaoCancelamento(null);
        return notaFiscal;
    }

    @Transactional
    public NotaFiscal corrigir(Long id, String texto){
        NotaFiscal notaFiscal = this.findById(id);
        if (notaFiscal.getStatus() != StatusNotaFiscal.AUTORIZADA) {
            throw new ItemInvalidoException("Só é possível emitir carta de correção para uma nota autorizada. Id: " + id + ", status atual: " + notaFiscal.getStatus());
        }
        if (texto == null || texto.trim().length() < 15) {
            throw new ItemInvalidoException("O texto da carta de correção deve ter ao menos 15 caracteres.");
        }

        NotaFiscalCorrecao correcao = new NotaFiscalCorrecao();
        correcao.setSequencia(notaFiscal.getCorrecoes().size() + 1);
        correcao.setTexto(texto);
        correcao.setStatus(StatusCorrecao.SOLICITADA);
        notaFiscal.adicionarCorrecao(correcao);

        contoraClient.corrigir(notaFiscal.getEmpresa().getContoraCompanyId(), notaFiscal.getContoraDocumentId(), texto);

        return notaFiscal;
    }

    // gera o DANFE localmente a partir do XML já salvo em disco (quando a nota foi autorizada
    // por este sistema) - evita bater na Contora de novo só pra reimprimir um DANFE. Deixa a
    // ObjetoNaoEncontradoException do storage subir sem tratar: o controller decide o que
    // responder, e o frontend usa o 404 pra saber que precisa pedir o XML avulso ao usuário.
    public byte[] gerarDanfeDoArquivoLocal(Long id){
        NotaFiscal notaFiscal = this.findById(id);
        byte[] xml = xmlStorageService.carregarPorNumero(notaFiscal.getNumero());
        return danfeGeneratorService.gerarDanfePdf(xml);
    }

    // mesmas regras do DANFE: usa o XML do evento já arquivado em disco; sem arquivo, o 404 do
    // storage sobe e o frontend oferece o envio do XML avulso
    public byte[] gerarPdfCancelamentoDoArquivoLocal(Long id){
        NotaFiscal notaFiscal = this.findById(id);
        byte[] xml = xmlStorageService.carregarCancelamento(notaFiscal.getNumero());
        return danfeGeneratorService.gerarPdf(xml, DanfeGeneratorService.TipoDocumento.CANCELAMENTO);
    }

    public byte[] gerarPdfCorrecaoDoArquivoLocal(Long id, Integer sequencia){
        NotaFiscal notaFiscal = this.findById(id);
        byte[] xml = xmlStorageService.carregarCorrecao(notaFiscal.getNumero(), sequencia);
        return danfeGeneratorService.gerarPdf(xml, DanfeGeneratorService.TipoDocumento.CORRECAO);
    }

    public byte[] baixarArtefato(Long id, String artefato){
        NotaFiscal notaFiscal = this.findById(id);
        if (notaFiscal.getContoraDocumentId() == null) {
            throw new ItemInvalidoException("A nota fiscal ainda não foi enviada à Contora. Id: " + id);
        }
        return contoraClient.baixarArtefato(notaFiscal.getEmpresa().getContoraCompanyId(), notaFiscal.getContoraDocumentId(), artefato);
    }

    // formato do GET .../status: campos aninhados em "lifecycle" e "sefaz"
    @SuppressWarnings("unchecked")
    private void aplicarAtualizacaoStatusPolling(NotaFiscal notaFiscal, Map<String, Object> dados){
        Object lifecycleObj = dados.get("lifecycle");
        if (!(lifecycleObj instanceof Map<?, ?> lifecycle)) return;

        Object status = lifecycle.get("status");
        if (status == null) return;

        Map<String, Object> sefaz = dados.get("sefaz") instanceof Map<?, ?> sefazMap ? (Map<String, Object>) sefazMap : Map.of();

        boolean jaEstavaAutorizada = notaFiscal.getStatus() == StatusNotaFiscal.AUTORIZADA;

        switch (status.toString()) {
            case "authorized" -> {
                // lifecycle.status continua "authorized" mesmo depois de pedir cancelamento
                // (o cancelamento vive à parte em data.cancellation) - não pode voltar a AUTORIZADA
                // enquanto a confirmação do cancelamento ainda não chegou, senão perde o rastro do pedido
                if (notaFiscal.getStatus() != StatusNotaFiscal.CANCELAMENTO_SOLICITADO) {
                    notaFiscal.setStatus(StatusNotaFiscal.AUTORIZADA);
                }
                notaFiscal.setChaveAcesso(stringOu(sefaz.get("access_key")));
                notaFiscal.setProtocoloAutorizacao(stringOu(sefaz.get("protocol")));

                // salva o XML só na primeira vez que a nota vira AUTORIZADA (o polling roda a cada
                // 30s e continuaria batendo "authorized" indefinidamente enquanto a nota não muda de status)
                if (!jaEstavaAutorizada && notaFiscal.getStatus() == StatusNotaFiscal.AUTORIZADA) {
                    salvarXmlArtefato(notaFiscal, "xml_authorized");
                }
            }
            case "error" -> {
                notaFiscal.setStatus(StatusNotaFiscal.REJEITADA);
                String motivo = extrairMensagem(sefaz);
                if (motivo == null) {
                    // a Contora pode mudar o nome do campo da mensagem sem avisar - loga o payload
                    // inteiro pra dar pra descobrir o campo certo em vez de ficar sem motivo nenhum
                    log.warn("Nota fiscal {} rejeitada pela SEFAZ mas nenhum campo de mensagem conhecido " +
                            "foi encontrado no payload da Contora. sefaz={}", notaFiscal.getId(), sefaz);
                }
                notaFiscal.setMotivoRejeicao(motivo);
            }
            case "draft", "built_unsigned", "built_signed", "authorize_pending" -> notaFiscal.setStatus(StatusNotaFiscal.ENVIADA);
            default -> { }
        }

        aplicarStatusCancelamento(notaFiscal, dados.get("cancellation"));
        aplicarStatusCorrecao(notaFiscal, dados.get("correction"));
    }

    // cancelamento/correção vivem em objetos separados na resposta (data.cancellation, data.correction),
    // não em lifecycle.status - a nota continua "authorized" mesmo com um cancelamento rejeitado pela SEFAZ
    // (ex: fora do prazo legal de cancelamento), então usamos cancellation.status para diferenciar
    // rejeição (volta a AUTORIZADA, guardando o motivo) de confirmação (protocol presente -> CANCELADA)
    @SuppressWarnings("unchecked")
    private void aplicarStatusCancelamento(NotaFiscal notaFiscal, Object cancellationObj){
        if (!(cancellationObj instanceof Map<?, ?> cancellationMap)) return;
        Map<String, Object> cancellation = (Map<String, Object>) cancellationMap;

        if ("rejected".equals(stringOu(cancellation.get("status")))) {
            notaFiscal.setStatus(StatusNotaFiscal.AUTORIZADA);
            notaFiscal.setMotivoRejeicaoCancelamento(extrairMensagem(cancellation));
            return;
        }

        if (cancellation.get("protocol") != null && notaFiscal.getStatus() != StatusNotaFiscal.CANCELADA) {
            notaFiscal.setStatus(StatusNotaFiscal.CANCELADA);
            notaFiscal.setMotivoRejeicaoCancelamento(null);
            byte[] xml = contoraClient.baixarArtefato(notaFiscal.getEmpresa().getContoraCompanyId(), notaFiscal.getContoraDocumentId(), "xml_cancelled");
            xmlStorageService.salvarCancelamento(notaFiscal, xml);
        }
    }

    // "correction" na resposta de status reflete só a última carta de correção registrada;
    // casamos pelo número de sequência (que controlamos nós mesmos ao criar o registro local)
    // pra achar qual das nossas correções isso confirma, e só mexemos nela enquanto ainda está SOLICITADA
    @SuppressWarnings("unchecked")
    private void aplicarStatusCorrecao(NotaFiscal notaFiscal, Object correctionObj){
        if (!(correctionObj instanceof Map<?, ?> correctionMap)) return;
        Map<String, Object> correction = (Map<String, Object>) correctionMap;

        Object sequenciaObj = correction.get("sequence");
        if (sequenciaObj == null) return;
        Integer sequencia = Integer.parseInt(sequenciaObj.toString());

        NotaFiscalCorrecao correcao = notaFiscal.getCorrecoes().stream()
                .filter(c -> sequencia.equals(c.getSequencia()) && c.getStatus() == StatusCorrecao.SOLICITADA)
                .findFirst()
                .orElse(null);
        if (correcao == null) return;

        String status = stringOu(correction.get("status"));
        if ("accepted".equals(status)) {
            correcao.setStatus(StatusCorrecao.ACEITA);
            correcao.setProtocolo(stringOu(correction.get("protocol")));
            byte[] xml = contoraClient.baixarArtefato(notaFiscal.getEmpresa().getContoraCompanyId(), notaFiscal.getContoraDocumentId(), "xml_correction");
            xmlStorageService.salvarCorrecao(notaFiscal, correcao.getSequencia(), xml);
        } else if ("rejected".equals(status)) {
            correcao.setStatus(StatusCorrecao.REJEITADA);
            correcao.setMotivoRejeicao(extrairMensagem(correction));
        }
    }

    // busca o artefato XML correspondente na Contora e arquiva localmente. Chamado dentro de
    // aplicarAtualizacaoStatusPolling (@Transactional via atualizarStatus): se isso falhar, a
    // transação inteira sobe exceção e reverte - a nota só assume o novo status no banco depois
    // que o XML foi salvo com sucesso, evitando ficar AUTORIZADA/CANCELADA sem o XML arquivado
    private void salvarXmlArtefato(NotaFiscal notaFiscal, String artefato){
        byte[] xml = contoraClient.baixarArtefato(notaFiscal.getEmpresa().getContoraCompanyId(), notaFiscal.getContoraDocumentId(), artefato);
        xmlStorageService.salvar(notaFiscal, xml);
    }

    private String stringOu(Object valor){
        return valor != null ? valor.toString() : null;
    }

    // nomes de campo candidatos pra mensagem de erro/rejeição da SEFAZ - a documentação da Contora
    // não é totalmente estável quanto a esse nome, então tenta várias chaves plausíveis antes de desistir
    private static final List<String> CHAVES_MENSAGEM_ERRO = List.of(
            "status_message", "message", "reason", "description", "error_message", "rejection_reason"
    );

    private String extrairMensagem(Map<String, Object> dados){
        for (String chave : CHAVES_MENSAGEM_ERRO) {
            String valor = stringOu(dados.get(chave));
            if (!isBlank(valor)) {
                return valor;
            }
        }
        return null;
    }

    private boolean isBlank(String valor){
        return valor == null || valor.isBlank();
    }

    private Transportadora resolverTransportadora(Long transportadoraId){
        return transportadoraId != null ? transportadoraService.findById(transportadoraId) : null;
    }

    // rateia um desconto único da nota entre os itens, proporcionalmente ao valor bruto de cada um
    // (mesmo critério que a Contora usa pra ratear frete/seguro entre items[].freight/insurance) -
    // o resíduo do arredondamento vai pro item de maior valor, pra soma bater exatamente com o informado
    private List<BigDecimal> ratearDesconto(List<NotaFiscalItemRequestDTO> itens, BigDecimal descontoTotal){
        List<BigDecimal> bases = itens.stream()
                .map(i -> i.getValorUnitario().multiply(i.getQuantidade()))
                .toList();
        BigDecimal totalBase = bases.stream().reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalBase.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ItemInvalidoException("Não é possível ratear o desconto, pois o valor total dos itens é zero.");
        }
        if (descontoTotal.compareTo(BigDecimal.ZERO) < 0 || descontoTotal.compareTo(totalBase) > 0) {
            throw new ItemInvalidoException("Desconto total inválido. O valor deve ser maior ou igual a zero e no máximo igual ao valor total dos itens.");
        }

        List<BigDecimal> descontos = new ArrayList<>();
        BigDecimal somaParcial = BigDecimal.ZERO;
        int indiceMaiorBase = 0;
        BigDecimal maiorBase = BigDecimal.ZERO;

        for (int i = 0; i < bases.size(); i++) {
            BigDecimal base = bases.get(i);
            BigDecimal desconto = descontoTotal.multiply(base).divide(totalBase, 2, RoundingMode.HALF_UP);
            descontos.add(desconto);
            somaParcial = somaParcial.add(desconto);
            if (base.compareTo(maiorBase) > 0) {
                maiorBase = base;
                indiceMaiorBase = i;
            }
        }

        BigDecimal residuo = descontoTotal.subtract(somaParcial);
        if (residuo.compareTo(BigDecimal.ZERO) != 0) {
            descontos.set(indiceMaiorBase, descontos.get(indiceMaiorBase).add(residuo));
        }

        return descontos;
    }
}
