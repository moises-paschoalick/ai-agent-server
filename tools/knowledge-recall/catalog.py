"""
The product catalog of the recall test: 18 files of 18 made-up products each. Everything comes from the tables below and
from the position of the product, with nothing random, so the text is always the same. Products of a category are alike
on purpose, and so are their codes (4520, 4502, 4250): finding the right one is what the test is about.
"""

LINES = ["Brisa", "Serena", "Alvorada", "Mirante", "Horizonte", "Jangada"]
DIGITS = ["4520", "4502", "4250", "4205", "4052", "4025", "5420", "5402", "5240", "5204", "5042", "5024",
          "2540", "2504", "2450", "2405", "2054", "2045"]
VERSIONS = "ABC"
COLORS = ["branco", "preto", "cinza", "azul-marinho", "verde-oliva", "vermelho", "areia"]

# slug, prefix, product, sizes, unit, power (None: not electric), base weight, uses, care, extras
CATEGORIES = [
    ("ventiladores", "VT", "Ventilador de mesa", [30, 40, 50], "cm", 60, 2.1,
     ["quartos pequenos, porque faz pouco ruído na primeira velocidade", "salas com pé-direito alto, onde o ar custa a circular",
      "escritórios em casa, sobre a mesa ou no chão"],
     ["Desligue da tomada e solte a grade para limpar as pás com pano úmido.", "Não use o aparelho com a grade solta nem perto de cortinas."],
     ["três velocidades e oscilação de um lado para o outro", "timer de até 4 horas e base antiderrapante", "controle remoto e inclinação ajustável"]),
    ("liquidificadores", "LQ", "Liquidificador", [2, 3, 4], "litros", 700, 1.9,
     ["vitaminas e sucos do dia a dia", "massas de bolo e panqueca, que pedem mais força", "sopas mornas e molhos em maior quantidade"],
     ["Bata água com uma gota de detergente por 20 segundos e enxágue.", "Não coloque líquidos ferventes na jarra e não ligue o motor vazio."],
     ["jarra de vidro e quatro lâminas", "jarra de plástico resistente e função pulsar", "filtro para sucos e seis lâminas"]),
    ("panelas-eletricas", "PE", "Panela elétrica de arroz", [5, 7, 10], "xícaras", 500, 2.4,
     ["famílias pequenas que cozinham todos os dias", "quem prepara arroz e legumes ao mesmo tempo", "almoços com muita gente"],
     ["Lave a cuba com esponja macia, sem palha de aço.", "Seque o fundo da cuba antes de encaixá-la na base."],
     ["cuba antiaderente e modo manter aquecido", "bandeja para cozinhar no vapor", "tampa de vidro com saída de vapor"]),
    ("aspiradores", "AS", "Aspirador de pó", [1, 2, 3], "litros", 1200, 4.2,
     ["pisos frios e tapetes baixos", "casas com animais, por causa da escova para pelos", "sofás, cortinas e o interior do carro"],
     ["Esvazie o reservatório quando a marca de limite for atingida.", "Lave o filtro a cada dois meses e só recoloque depois de seco."],
     ["filtro lavável e bocal para cantos", "escova giratória para pelos", "mangueira de 2 metros e rodas de borracha"]),
    ("cafeteiras", "CF", "Cafeteira elétrica", [15, 20, 30], "cafés", 800, 1.7,
     ["o café da manhã da família", "escritórios com poucas pessoas", "quem gosta de deixar tudo programado na noite anterior"],
     ["Passe água com vinagre branco uma vez por mês para tirar o calcário.", "Não lave a base debaixo da torneira."],
     ["filtro permanente e placa aquecida", "jarra térmica de aço", "relógio e início programado"]),
    ("luminarias", "LM", "Luminária de piso", [120, 150, 180], "cm", 12, 3.3,
     ["cantos de leitura, com a luz voltada para baixo", "salas de estar, como luz indireta", "quartos, ao lado da cama"],
     ["Limpe a cúpula com pano seco ou espanador.", "Troque a lâmpada só com a luminária fria e fora da tomada."],
     ["cúpula de tecido e interruptor no fio", "haste articulada de metal", "três níveis de brilho"]),
    ("furadeiras", "FD", "Furadeira de impacto", [10, 13, 16], "mm", 650, 1.8,
     ["furos em madeira e metal fino", "paredes de alvenaria e concreto leve", "montagem de móveis e pequenos reparos"],
     ["Use óculos de proteção e prenda bem a broca antes de ligar.", "Limpe as entradas de ar do motor depois de furar alvenaria."],
     ["maleta e jogo com 6 brocas", "punho lateral e limitador de profundidade", "velocidade variável e reversão"]),
    ("escrivaninhas", "ES", "Escrivaninha", [90, 120, 150], "cm", None, 19.0,
     ["um computador portátil e pouco espaço", "dois monitores lado a lado", "o quarto de estudos das crianças"],
     ["Limpe com pano levemente úmido e seque em seguida.", "Reaperte os parafusos a cada seis meses."],
     ["duas gavetas com corrediças metálicas", "passagem para fios no tampo", "prateleira lateral reversível"]),
    ("cadeiras", "CD", "Cadeira de escritório", [90, 110, 130], "kg", None, 11.5,
     ["jornadas longas de trabalho", "mesas de altura padrão", "uso leve, por poucas horas ao dia"],
     ["Aspire o assento uma vez por semana e não use alvejante.", "Limpe os rodízios quando a cadeira ficar presa no piso."],
     ["encosto em tela e apoio lombar", "braços com regulagem de altura", "assento de espuma injetada e apoio de cabeça"]),
    ("colchoes", "CL", "Colchão de molas", [88, 138, 158], "cm", None, 21.0,
     ["quem dorme de lado e prefere um toque macio", "quem dorme de costas e quer mais firmeza", "casais com pesos diferentes"],
     ["Gire o colchão da cabeça para os pés a cada três meses.", "Não molhe o tecido e deixe arejar ao trocar os lençóis."],
     ["molas ensacadas e camada de espuma", "tecido antiácaro e bordas reforçadas", "duas faces de uso"]),
    ("purificadores", "PA", "Purificador de água", [1, 2, 3], "litros", 90, 5.1,
     ["cozinhas com ponto de água ao lado da pia", "famílias que bebem muita água gelada", "escritórios e recepções"],
     ["Troque o filtro a cada seis meses ou quando a luz de aviso acender.", "Limpe a bandeja de pingos toda semana."],
     ["água natural e gelada", "três etapas de filtragem", "trava de segurança e bandeja removível"]),
    ("churrasqueiras", "CH", "Churrasqueira elétrica", [35, 45, 60], "cm", 1500, 4.8,
     ["varandas de apartamento, porque faz pouca fumaça", "refeições para até quatro pessoas", "reuniões com mais convidados"],
     ["Encha a bandeja com água antes de ligar, para reduzir a fumaça.", "Espere esfriar para retirar a grelha e lavar."],
     ["grelha removível e bandeja para gordura", "termostato com cinco posições", "tampa de vidro e alças frias"]),
    ("batedeiras", "BT", "Batedeira planetária", [4, 5, 6], "litros", 450, 3.9,
     ["massas de pão e pizza", "claras em neve e coberturas", "quem faz bolos para vender"],
     ["Encaixe o batedor só com o aparelho desligado.", "Lave a tigela e os batedores à mão, com detergente neutro."],
     ["tigela de aço e três batedores", "oito velocidades e protetor contra respingos", "base com ventosas"]),
    ("ferros-de-passar", "FP", "Ferro de passar a vapor", [200, 250, 300], "ml", 1300, 1.1,
     ["camisas e tecidos de algodão", "roupas delicadas, com o termostato no mínimo", "cortinas, com o jato na vertical"],
     ["Esvazie o reservatório de água depois do uso.", "Limpe a base morna com pano úmido e nunca com objetos pontiagudos."],
     ["base antiaderente e spray", "sistema antigotejamento", "desligamento automático"]),
    ("estantes", "ET", "Estante", [80, 100, 120], "cm", None, 24.0,
     ["livros e caixas organizadoras", "separar ambientes sem fechar a passagem de luz", "plantas e objetos de decoração"],
     ["Fixe a estante na parede com os suportes que vêm na caixa.", "Coloque os itens mais pesados nas prateleiras de baixo."],
     ["cinco prateleiras com altura regulável", "nichos abertos dos dois lados", "duas portas e pés niveladores"]),
    ("aquecedores", "AQ", "Aquecedor a óleo", [7, 9, 11], "aletas", 900, 7.2,
     ["quartos, porque não resseca muito o ar", "salas médias com portas fechadas", "banheiros secos, longe do chuveiro"],
     ["Não cubra o aparelho com roupas ou toalhas.", "Guarde na vertical, com o cabo enrolado no suporte."],
     ["rodízios e porta-fio", "três níveis de calor e termostato", "proteção contra tombamento"]),
    ("balancas", "BL", "Balança digital", [5, 10, 150], "kg", None, 0.6,
     ["receitas que pedem medidas exatas", "porções de alimentos e encomendas pequenas", "acompanhar o peso em casa"],
     ["Troque as pilhas quando o visor piscar.", "Use sempre sobre uma superfície plana e firme."],
     ["função tara e desligamento automático", "visor iluminado", "plataforma de vidro temperado"]),
    ("umidificadores", "UM", "Umidificador de ar", [2, 3, 4], "litros", 25, 1.3,
     ["quartos de criança durante o inverno", "ambientes com ar-condicionado", "escritórios fechados"],
     ["Troque a água todos os dias e seque o reservatório antes de guardar.", "Não use essências que não sejam solúveis em água."],
     ["névoa fria e luz noturna", "sensor de umidade", "bico giratório e desligamento sem água"]),
]


def number(value):
    return f"{value:.1f}".replace(".", ",")


def product(category, index):
    _, prefix, kind, sizes, unit, power, weight, uses, care, extras = category
    shift = sum(map(ord, prefix))
    size = sizes[index % 3]
    code = f"{prefix}-{DIGITS[(index * 7 + shift) % 18]}-{VERSIONS[(index // 3 + shift) % 3]}"
    name = f"{kind} {LINES[index // 3]} {size}"
    color = COLORS[(index * 3 + shift) % 7]
    kilos = number(weight + index * 0.3 + (index % 3) * 0.8)
    warranty = [12, 18, 24, 36][(index * 5 + shift) % 4]
    electric = "" if power is None else f"tensão de {[127, 220][(index + shift) % 2]} V, potência de {power + index * (power // 20 or 1)} W, "
    height, width, depth = 30 + (index * 11 + shift) % 70, 25 + (index * 13 + shift) % 60, 20 + (index * 17 + shift) % 45
    price = 89 + (index * 137 + shift * 3) % 900
    return f"""## {name}

O {name} tem {extras[index % 3]}. É indicado para {uses[(index // 3) % 3]}. O acabamento é na cor {color}, e a medida de referência do modelo é {size} {unit}.

Ficha técnica do {code}: {electric}peso de {kilos} kg, cor {color} e garantia do fabricante de {warranty} meses.

Medidas da embalagem: {height} cm de altura, {width} cm de largura e {depth} cm de profundidade. A caixa traz o produto, o manual em português, o certificado de garantia e os acessórios descritos acima. Confira se há espaço para abrir a embalagem perto do local de uso.

Uso e cuidados: {care[index % 2]} {care[(index + 1) % 2]} Guarde o manual, porque ele traz os desenhos das peças e a lista de postos autorizados.

Preço de tabela de R$ {price},90, sujeito a alteração sem aviso. As condições de parcelamento, troca e entrega são as mesmas dos outros produtos da loja. O modelo da linha {LINES[index // 3]} combina com os demais itens da mesma linha, que seguem o mesmo desenho. Para comprar várias unidades, consulte o estoque da loja mais próxima antes de fechar o pedido, porque a reposição desta linha é feita uma vez por mês.
"""


def documents():
    """File name -> text."""
    return {f"catalogo-{c[0]}.md": f"# Catálogo: {c[0].replace('-', ' ')}\n\n" + "\n".join(product(c, i) for i in range(18))
            for c in CATEGORIES}
