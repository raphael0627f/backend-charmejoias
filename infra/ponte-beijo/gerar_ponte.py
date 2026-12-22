"""Gera ponte-beijo.sql a partir das migrações da main. Uso: python gerar_ponte.py <pasta db/migration da Beijo>

A ponte não reescreve nenhuma migração: executa os próprios arquivos V40..V106 da main, numa única transação,
pulando os que a Beijo já tem sob outro número, e regrava o flyway_schema_history com a linha do tempo comum."""
import pathlib, re, sys, zlib

AQUI = pathlib.Path(__file__).resolve().parent
MAIN = AQUI.parents[1] / 'src/main/resources/db/migration'
ULTIMA = 106
# versão da main -> versão da Beijo que já fez a mesma coisa (não executa; só registra no histórico)
JA_NA_BEIJO = {42: 'V46 (desconto do pré-acerto)', 50: 'V47 (permissão de backup)'}


def migracoes(pasta):
    achadas = {}
    for f in pathlib.Path(pasta).glob('V*__*.sql'):
        versao, descricao = re.match(r'V(\d+)__(.*)\.sql$', f.name).groups()
        achadas[int(versao)] = (f, descricao.replace('_', ' '))
    return achadas


def checksum(arquivo):
    # mesmo cálculo do Flyway: CRC32 das linhas sem o fim de linha (e sem BOM), como inteiro com sinal
    crc = 0
    for linha in arquivo.read_text(encoding='utf-8-sig').splitlines():
        crc = zlib.crc32(linha.encode('utf-8'), crc)
    return crc - (1 << 32) if crc >= 1 << 31 else crc


def texto(valor):
    return "'" + str(valor).replace("'", "''") + "'"


def gerar(pasta_beijo):
    main, beijo = migracoes(MAIN), migracoes(pasta_beijo)
    assert sorted(main) == list(range(1, ULTIMA + 1)), 'a main mudou: revise a ponte'
    assert sorted(beijo) == list(range(1, 48)), 'a Beijo não está em V47'
    for v in range(1, 40):
        assert checksum(main[v][0]) == checksum(beijo[v][0]), f'V{v} difere entre os dois sistemas'

    esperado = ',\n'.join(f"        ({v}, {checksum(beijo[v][0])})" for v in range(1, 48))
    partes = [(AQUI / 'preparacao.sql').read_text(encoding='utf-8').replace('/*HISTORICO_BEIJO*/', esperado)]
    for v in range(40, ULTIMA + 1):
        arquivo, _ = main[v]
        if v in JA_NA_BEIJO:
            partes.append(f'-- {arquivo.name}: não executada, a Beijo já tem pela {JA_NA_BEIJO[v]}\n')
            continue
        sql = arquivo.read_text(encoding='utf-8-sig').replace('\r\n', '\n').rstrip()
        assert '${' not in sql, arquivo.name
        partes.append(f'\\echo {arquivo.name}\n{sql}\n;\n')
    linhas = ',\n'.join(
        f"    ({v}, {texto(v)}, {texto(main[v][1])}, {texto(main[v][0].name)}, {checksum(main[v][0])})"
        for v in range(40, ULTIMA + 1))
    partes.append((AQUI / 'finalizacao.sql').read_text(encoding='utf-8').replace('/*HISTORICO_MAIN*/', linhas))
    saida = AQUI / 'ponte-beijo.sql'
    saida.write_bytes('\n'.join(partes).encode('utf-8'))
    print(saida.name, 'gerada')


if __name__ == '__main__':
    gerar(sys.argv[1])
