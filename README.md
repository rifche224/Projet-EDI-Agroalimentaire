# EDI Gateway — Fromagerie Dupont × Carrefour

**Système d'intégration B2B automatisé pour les échanges EDI ORDERS/ORDRSP/DESADV via AS2**

| Aspect | Détail |
|--------|--------|
| **Status** | 🟢 Phase 1 (Development) |
| **Stack** | Python 3.11 + Java 17 + PostgreSQL |
| **Standard** | GS1 EDIFACT D01B (AS2 RFC 4130) |

---

## 🚀 Quickstart (5 min)

### Prérequis

```bash
python3 --version          # >= 3.11
java -version              # >= 17
mvn -v                     # >= 3.8
```

### Installation

```bash
# Setup
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
bash scripts/generate_certs.sh

# Build Java
cd java && mvn clean package -q && cd ..

# Test
pytest tests/ -v
mvn -f java/pom.xml test

# Run (dev)
flask --app python/app.py run --debug
java -jar java/target/edi-gateway.jar    # (autre terminal)
```

---

## 📋 Structure

```
├── python/              # Code métier (parser, validator, DB)
├── java/                # AS2 Gateway + XSLT
├── xslt/                # Transformations EDIFACT → XML
├── xsd/                 # Validation schémas
├── sql/                 # Schéma BDD + requêtes support
├── tests/               # Fixtures + test suites
├── scripts/             # generate_certs.sh (certificats)
├── docs/                # Architecture, API, deployment
└── Spec-fonctionnelle/  # Specs client
```

---

## 🔒 Sécurité

- ✅ `.env` jamais commité (`.gitignore` l'empêche)
- ✅ Secrets en variables d'env seulement
- ✅ Certificats en KeyStore Java chiffré
- ✅ Audit log complet (SHA-256)

---

**Status :** Phase 1 — Setup environnement + AS2 Gateway (24/03/2026)
