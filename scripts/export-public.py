#!/usr/bin/env python3
"""Exports the public repository: code, examples and the guide, without the other docs, OpenSpec or tests.

Usage: scripts/export-public.py <public-repo-dir> [ref]   (ref defaults to HEAD)

Only files committed at <ref> and listed in INCLUDE are exported (so .env, data/, build/ and
node_modules/ never go). Then EXCLUDE is removed, links to private-only paths are rewritten and
public/ is laid over the result. Everything in <public-repo-dir> except .git is replaced. The
script fails, leaving the target untouched, if a reference to a private-only path is left.
Nothing is committed: review with git diff in the public repository.
"""
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

INCLUDE = [
    "backend", "frontend", "docker", "examples", "docs/guide", ".github/assets",
    "Dockerfile", ".dockerignore", "docker-compose.yml", "docker-compose.integration.yml", ".env.example",
    "LICENSE", "README.md", "README.pt-BR.md", ".gitignore", ".gitattributes",
]

EXCLUDE = [
    "backend/src/test", "backend/FLOW.md", "backend/FLOW-TOOLS.md",
    "frontend/**/*.test.ts", "frontend/**/*.test.tsx",
    "examples/js", "examples/python",
]

STREAMING = "docs/guide/sync-api.md#streaming"
PUBLIC_REPO = "ai-agent-server"


README_EDITS = [
    ("e2e/         Node-RED end-to-end suite with a mock LLM, and the provider smoke test\n", ""),
    ("docs/        Guide, API reference, master spec and features\n", "docs/        Guide\n"),
    ("openspec/    Specs and changes (OpenSpec)\n", ""),
    ("| [API reference](docs/collection/) | OpenAPI file and Postman collection |\n", ""),
    ("tech stack, tests, packages, roadmap", "tech stack, packages, roadmap"),
]

README_PT_EDITS = [
    ("e2e/         Testes de ponta a ponta com Node-RED e LLM simulado, e o teste rápido dos provedores\n", ""),
    ("docs/        Guia, referência da API, especificação geral e features\n", "docs/        Guia\n"),
    ("openspec/    Specs e changes (OpenSpec)\n", ""),
    ("| [Referência da API](docs/collection/) | arquivo OpenAPI e coleção do Postman (em inglês) |\n", ""),
    ("tecnologias, testes, pacotes, roadmap", "tecnologias, pacotes, roadmap"),
]


def readme(name, edits):
    def transform(text):
        for old, new in edits:
            text = replace_once(text, old, new, name)
        text = text.replace("moises-paschoalick/ai-java-spring-langchain4j", f"moises-paschoalick/{PUBLIC_REPO}")
        return text.replace("docs/deployment.", "DEPLOYMENT.")
    return transform


def guide(name, *edits):
    """A page of docs/guide: the edits, plus the links to the deployment page, which goes to the root."""
    def transform(text):
        for old, new in edits:
            text = replace_once(text, old, new, name)
        return text.replace("`docs/deployment.", "`DEPLOYMENT.").replace("](../deployment.", "](../../DEPLOYMENT.")
    return transform


def configuration_guide(text):
    # Providers table: the smoke test is not public
    text, n = re.subn(r"\| (?:not yet \(\[smoke test\]\([^)]*\)\)|see \[smoke test\]\([^)]*\)) \|", "| not yet |", text)
    if n != 4:
        sys.exit("configuration.md: providers table changed, update scripts/export-public.py")
    return guide("configuration.md", ("(optional: container run and E2E tests)", "(optional: container run)"))(text)


def development_guide(text):
    # The Tests section goes whole, up to the next heading of its level
    text, n = re.subn(r"## Tests\n.*?\n(?=## )", "", text, count=1, flags=re.S)
    if n != 1:
        sys.exit("development.md: Tests section not found")
    text = re.sub(r" \(0\d\d\)", "", text)
    return guide(
        "development.md",
        ("(Vitest for tests; nginx in the container)", "(nginx in the container)"),
        (", `docker-compose.e2e.yml` and `e2e/` (Node-RED E2E with a mock LLM), `.github/workflows/ci.yml`, `backend/src/test/resources/contract/` (contract fixtures), and", ", `.github/workflows/ci.yml`, and"),
        ("(client examples: n8n flows, Node-RED, Python, JavaScript, Java)", "(client examples: n8n flows, Node-RED, Java)"),
        ("channel and message → nodes and edges of the flow (tested with Vitest)", "channel and message → nodes and edges of the flow"),
        ("backend responses → UI types (tested with Vitest)", "backend responses → UI types"),
        ("Delivered in OpenSpec changes, in order:", "Delivered, in order:"),
        ("contract tests, E2E and container. See [`docs/features/check-list.md`](../features/check-list.md).", "container."),
        (" `file_search` with pgvector, and running the E2E suite in CI.", " and `file_search` with pgvector."),
        ("joined the repository in feature 011, which", "joined the repository later, which"),
    )(text)


def deployment(text):
    text = text.replace("](guide/", "](docs/guide/").replace('href="deployment.', 'href="DEPLOYMENT.')
    return text.replace("](../docker-compose.yml)", "](docker-compose.yml)").replace("](../README.", "](README.")


def configuration_guide_pt(text):
    text, n = re.subn(r"\| (?:ainda não \(\[teste rápido\]\([^)]*\)\)|veja o \[teste rápido\]\([^)]*\)) \|", "| ainda não |", text)
    if n != 4:
        sys.exit("configuration.pt-BR.md: providers table changed, update scripts/export-public.py")
    return guide("configuration.pt-BR.md", ("(opcional: execução em container e testes E2E)", "(opcional: execução em container)"))(text)


def development_guide_pt(text):
    text, n = re.subn(r"## Testes\n.*?\n(?=## )", "", text, count=1, flags=re.S)
    if n != 1:
        sys.exit("development.pt-BR.md: Testes section not found")
    text = re.sub(r" \(0\d\d\)", "", text)
    return guide(
        "development.pt-BR.md",
        ("(Vitest nos testes; nginx no container)", "(nginx no container)"),
        (", `docker-compose.e2e.yml` e `e2e/` (E2E do Node-RED com LLM simulado), `.github/workflows/ci.yml`, `backend/src/test/resources/contract/` (exemplos do contrato) e", ", `.github/workflows/ci.yml` e"),
        ("(exemplos de clientes: flows do n8n, Node-RED, Python, JavaScript, Java)", "(exemplos de clientes: flows do n8n, Node-RED, Java)"),
        ("canal e mensagem → nós e ligações do fluxo (testado com Vitest)", "canal e mensagem → nós e ligações do fluxo"),
        ("respostas do backend → tipos da interface (testado com Vitest)", "respostas do backend → tipos da interface"),
        ("Entregue em changes do OpenSpec, nesta ordem:", "Entregue nesta ordem:"),
        ("testes de contrato, E2E e container. Veja [`docs/features/check-list.md`](../features/check-list.md).", "container."),
        ("streaming e run steps nas runs do `/v1`, `file_search` com pgvector e a suíte E2E no CI.", "streaming e run steps nas runs do `/v1` e `file_search` com pgvector."),
        ("entrou no repositório na feature 011, que também", "entrou no repositório depois, o que também"),
    )(text)


def frontend_readme(text):
    text = replace_once(text, "and was adapted to this backend in feature 011.", "and was adapted to this backend.", "frontend/README.md")
    return re.sub(r"^npm test .*\n", "", text, flags=re.M)


def dockerignore(text):
    return re.sub(r"^(docs|openspec|e2e)/\n", "", text, flags=re.M)


def package_json(text):
    data = json.loads(text)
    data["scripts"].pop("test", None)
    return json.dumps(data, indent=2, ensure_ascii=False) + "\n"


def examples_readme(text):
    text = replace_once(text, "(ver [`docs/streaming-sse.md`](../docs/streaming-sse.md))", f"(ver [Streaming](../{STREAMING}))", "examples/README.md")
    text = replace_once(text, "| [`python/`](python/) | clientes em Python |\n", "", "examples/README.md")
    return replace_once(text, "| [`js/`](js/) | clientes em JavaScript (navegador e Node) |\n", "", "examples/README.md")


def java_readme(text):
    return replace_once(text, "[`docs/streaming-sse.md`](../../docs/streaming-sse.md)", f"[Streaming](../../{STREAMING})", "examples/java/README.md")


def node_red_readme(text):
    text = replace_once(text, "ia-java-spring-langchain4j_default", f"{PUBLIC_REPO}_default", "examples/node-red/README.md")
    return replace_once(
        text,
        " Os flows da suíte E2E ficam em [`e2e/node-red/`](../../e2e/node-red/) (pedidos, clima e retentativa) e servem de referência para o ciclo com polling e `submit_tool_outputs`.",
        "", "examples/node-red/README.md")


MIGRATIONS = "backend/src/main/resources/db/migration/"

TRANSFORMS = {
    # Comments only. These migrations differ from the private repository's, so a database migrated by the
    # private build needs a one-time "flyway repair" before it runs this one
    MIGRATIONS + "V1__init.sql": lambda text: replace_once(text, "-- AgentCore storage (", "-- Agent Server storage (", "V1__init.sql"),
    MIGRATIONS + "V2__audit_ttft.sql": lambda text: replace_once(text, " (feature 018);", ";", "V2__audit_ttft.sql"),
    "README.md": readme("README.md", README_EDITS),
    "README.pt-BR.md": readme("README.pt-BR.md", README_PT_EDITS),
    "docs/guide/configuration.md": configuration_guide,
    "docs/guide/development.md": development_guide,
    "docs/guide/running.md": guide("running.md", (
        "The flows of [`e2e/node-red/`](../../e2e/node-red/) and [`examples/node-red/`](../../examples/node-red/) work this way; the E2E suite itself runs on its own network with a mock LLM (see [`e2e/README.md`](../../e2e/README.md)).",
        "The flows of [`examples/node-red/`](../../examples/node-red/) work this way.")),
    "docs/guide/sync-api.md": guide(
        "sync-api.md",
        ("Full reference with request and response examples: [`docs/collection/`](../collection/), with an OpenAPI file (`openapi.yaml`, for Theneo, Swagger UI and similar tools) and a Postman collection you can run end to end.\n\n", ""),
        ("- Client examples (curl, JavaScript with `fetch`, Python) and the details: [`docs/streaming-sse.md`](../streaming-sse.md).\n", "")),
    "docs/guide/assistants-api.md": guide("assistants-api.md", (
        " The [E2E flows](../../e2e/README.md) are an example: they were written for the OpenAI Assistants API and run against this server by switching only those variables.", "")),
    "Dockerfile": lambda text: replace_once(text, "See docs/deployment.md.", "See DEPLOYMENT.md.", "Dockerfile"),
    "docs/guide/configuration.pt-BR.md": configuration_guide_pt,
    "docs/guide/development.pt-BR.md": development_guide_pt,
    "docs/guide/running.pt-BR.md": guide("running.pt-BR.md", (
        "Os flows de [`e2e/node-red/`](../../e2e/node-red/) e [`examples/node-red/`](../../examples/node-red/) funcionam assim; a suíte E2E roda em uma rede própria, com um LLM simulado (veja [`e2e/README.md`](../../e2e/README.md)).",
        "Os flows de [`examples/node-red/`](../../examples/node-red/) funcionam assim.")),
    "docs/guide/sync-api.pt-BR.md": guide(
        "sync-api.pt-BR.md",
        ("Referência completa, com exemplos de pedidos e respostas (em inglês): [`docs/collection/`](../collection/), com um arquivo OpenAPI (`openapi.yaml`, para Theneo, Swagger UI e ferramentas parecidas) e uma coleção do Postman que roda de ponta a ponta.\n\n", ""),
        ("- Exemplos de clientes (curl, JavaScript com `fetch`, Python) e os detalhes: [`docs/streaming-sse.md`](../streaming-sse.md).\n", "")),
    "docs/guide/assistants-api.pt-BR.md": guide("assistants-api.pt-BR.md", (
        " Os [flows E2E](../../e2e/README.md) são um exemplo: foram escritos para a Assistants API da OpenAI e rodam neste servidor trocando só essas variáveis.", "")),
    "frontend/README.md": frontend_readme,
    ".dockerignore": dockerignore,
    "backend/.dockerignore": dockerignore,
    "frontend/package.json": package_json,
    "examples/README.md": examples_readme,
    "examples/java/README.md": java_readme,
    "examples/node-red/README.md": node_red_readme,
}

# Private-only paths and names that must not appear in the export
FORBIDDEN = re.compile(r"agentcore|ia?-java-spring-langchain4j|docs/(?!guide/|\s)|openspec|feature 0\d\d|e2e/|src/test|smoke-providers|master-spec|check-list\.md", re.I)
# Links to other sites may have a docs/ of their own; links to our repositories are still checked
OTHER_SITES = re.compile(r"https?://(?!github\.com/moises-paschoalick/)[^\s)'\"`]+")
SKIP_CHECK = {".gitignore", "frontend/package-lock.json"}


def replace_once(text, old, new, name):
    if text.count(old) != 1:
        sys.exit(f"{name}: expected text not found, update scripts/export-public.py:\n  {old.strip()[:100]}")
    return text.replace(old, new)


def main():
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    target = Path(sys.argv[1]).resolve()
    ref = sys.argv[2] if len(sys.argv) == 3 else "HEAD"
    if not (target / ".git").is_dir():
        sys.exit(f"{target} is not a git repository: clone the public repository first")
    if target == ROOT:
        sys.exit("the target must be the public repository, not this one")

    with tempfile.TemporaryDirectory() as tmp:
        stage = Path(tmp)
        archive = subprocess.run(["git", "-C", str(ROOT), "archive", "--format=tar", ref, "--", *INCLUDE],
                                 check=True, capture_output=True).stdout
        subprocess.run(["tar", "-x", "-C", str(stage)], input=archive, check=True)

        for pattern in EXCLUDE:
            for path in stage.glob(pattern):
                shutil.rmtree(path) if path.is_dir() else path.unlink()

        for name, transform in TRANSFORMS.items():
            path = stage / name
            path.write_text(transform(path.read_text(encoding="utf-8")), encoding="utf-8")

        for suffix in (".md", ".pt-BR.md"):
            page = subprocess.run(["git", "-C", str(ROOT), "show", f"{ref}:docs/deployment{suffix}"],
                                  check=True, capture_output=True, text=True).stdout
            (stage / f"DEPLOYMENT{suffix}").write_text(deployment(page), encoding="utf-8")
        shutil.copytree(ROOT / "public", stage, dirs_exist_ok=True)

        leftovers = []
        for path in sorted(p for p in stage.rglob("*") if p.is_file()):
            rel = path.relative_to(stage).as_posix()
            if rel in SKIP_CHECK:
                continue
            try:
                lines = path.read_text(encoding="utf-8").splitlines()
            except UnicodeDecodeError:
                continue
            leftovers += [f"  {rel}:{i}: {line.strip()[:120]}" for i, line in enumerate(lines, 1) if FORBIDDEN.search(OTHER_SITES.sub("", line))]
        if leftovers:
            sys.exit("References to private-only paths left (target untouched):\n" + "\n".join(leftovers))

        for path in target.iterdir():
            if path.name != ".git":
                shutil.rmtree(path) if path.is_dir() else path.unlink()
        shutil.copytree(stage, target, dirs_exist_ok=True)

    sha = subprocess.run(["git", "-C", str(ROOT), "rev-parse", "--short", ref], check=True, capture_output=True, text=True).stdout.strip()
    print(f"Exported {ref} ({sha}) to {target}. Review with: git -C {target} status && git -C {target} diff")


if __name__ == "__main__":
    main()
