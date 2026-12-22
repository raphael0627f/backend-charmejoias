"""Chama as principais leituras (e uma escrita fictícia) no sistema ponteado. Imprime só códigos HTTP e contagens."""
import json, os, subprocess, sys, urllib.error, urllib.request

BASE = 'http://localhost:' + os.environ['PORTA']


def req(metodo, rota, token=None, corpo=None):
    r = urllib.request.Request(BASE + rota, method=metodo, data=json.dumps(corpo).encode() if corpo is not None else None,
                               headers={'Content-Type': 'application/json', **({'Authorization': 'Bearer ' + token} if token else {})})
    try:
        with urllib.request.urlopen(r) as resposta:
            dados = resposta.read()
            return resposta.status, json.loads(dados) if dados and 'json' in resposta.headers.get('Content-Type', '') else dados
    except urllib.error.HTTPError as e:
        return e.code, None


def banco(consulta):
    return subprocess.check_output(['psql', '-X', '-w', '-h', 'localhost', '-U', 'postgres', '-d', os.environ['BANCO'], '-At', '-c', consulta],
                                   text=True).strip()


status, login = req('POST', '/auth/login', corpo={'usuario': 'teste_ponte', 'senha': os.environ['SENHA']})
assert status == 200, f'login {status}'
token, erros = login['token'], []

# listas paginadas: o total da API tem de bater com o banco
for rota, consulta in [('/clientes', 'select count(*) from clientes'), ('/produtos?classe=PRODUTO', "select count(*) from produtos where classe='PRODUTO'"),
                       ('/produtos?classe=JOIA', "select count(*) from produtos where classe='JOIA'"), ('/consignacoes', 'select count(*) from consignacoes'),
                       ('/pre-acertos-consignacao', 'select count(*) from pre_acertos_consignacao'),
                       ('/acertos-consignacao', 'select count(*) from acertos_consignacao'), ('/acertos-joia', 'select count(*) from acertos_joia'),
                       ('/mostruarios', 'select count(*) from mostruarios'), ('/usuarios', None), ('/montagens', None), ('/pedidos', None), ('/notas-fiscais', None),
                       ('/contas-receber', None), ('/contas-pagar', None)]:
    status, corpo = req('GET', rota, token)
    pagina = corpo if isinstance(corpo, dict) else {}
    total = pagina.get('totalElements', pagina['page'].get('totalElements') if isinstance(pagina.get('page'), dict) else None)
    esperado = int(banco(consulta)) if consulta else None
    confere = '' if consulta is None else (' = banco' if total == esperado else f' DIFERE DO BANCO ({esperado})')
    print(f'  {status} GET {rota} total={total}{confere}')
    if status != 200 or 'DIFERE' in confere:
        erros.append(rota)

# leituras simples e um documento de cada tipo (o mais recente), com o relatório em PDF onde existe
alvos = ['/auth/me', '/configuracao-empresa', '/categorias', '/grupos', '/perfis']
for rota, tabela in [('/clientes', 'clientes'), ('/consignacoes', 'consignacoes'), ('/pre-acertos-consignacao', 'pre_acertos_consignacao'),
                     ('/acertos-consignacao', 'acertos_consignacao'), ('/acertos-joia', 'acertos_joia')]:
    ident = banco(f'select id from {tabela} order by created_at desc nulls last limit 1')
    if ident:
        alvos.append(f'{rota}/{ident}')
produto = banco("select id from produtos where classe='JOIA' order by id limit 1")
alvos.append(f'/produtos/{produto}')
acerto = banco('select id from acertos_joia order by id desc limit 1')
alvos.append(f'/acertos-joia/{acerto}/relatorio')
for rota in alvos:
    status, _ = req('GET', rota, token)
    modelo = '/'.join('{id}' if parte.isdigit() or len(parte) == 36 else parte for parte in rota.split('/'))
    print(f'  {status} GET {modelo}')
    if status != 200:
        erros.append(modelo)

# impressos da consignação (só quando a pasta de imagens da instalação foi informada)
if os.environ.get('LOGO_RELATORIO_PATH'):
    for tipo in ('PADRAO', 'JOIAS'):
        ident = banco('select id from consignacoes order by id desc limit 1')
        status, _ = req('GET', f'/consignacoes/{ident}/relatorio?tipo={tipo}', token)
        print(f'  {status} GET /consignacoes/{{id}}/relatorio?tipo={tipo}')
        if status != 200:
            erros.append('relatorio ' + tipo)

# escrita fictícia: prova que as sequências continuaram de onde a Beijo parou
for rota, corpo in [('/categorias', {'nome': 'ENSAIO PONTE'}), ('/mostruarios', {'descricao': 'ENSAIO PONTE'})]:
    status, _ = req('POST', rota, token, corpo)
    print(f'  {status} POST {rota}')
    if status not in (200, 201):
        erros.append('POST ' + rota)

if erros:
    sys.exit('smoke com erro: ' + ', '.join(erros))
