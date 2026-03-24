#!/bin/bash
# ============================================================================
# generate_certs.sh — Génération certificats AS2 auto-signés (Development)
# ============================================================================
# Usage: bash scripts/generate_certs.sh
# 
# Génère:
#   - Certificat privé Dupont (signature des messages)
#   - Certificat public Carrefour simulé (tests)
#   - Import dans Java KeyStore (.jks)
#
# ⚠️  USAGE DÉVELOPPEMENT SEULEMENT
# En production, utiliser certificats signés par CA reconnue
# ============================================================================

set -e  # Exit on error

# Configuration
KS_PASSWORD=${EDI_KS_PASSWORD:-"changeme_dev_only"}
KS_PATH=${EDI_KS_PATH:-"$(pwd)/edi-keystore.jks"}
VALIDITY_DAYS=${VALIDITY_DAYS:-"365"}

# Colors for output
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m' # No Color

echo -e "${GREEN}═══════════════════════════════════════════════════════════════${NC}"
echo -e "${GREEN}EDI AS2 Certificates Generator (Development)${NC}"
echo -e "${GREEN}═══════════════════════════════════════════════════════════════${NC}"

# Step 1: Generate Dupont private key + self-signed cert
echo -e "\n${GREEN}[1/4]${NC} Génération clé privée Fromagerie Dupont (RSA 2048, ${VALIDITY_DAYS}j)..."
openssl req -x509 -newkey rsa:2048 -keyout /tmp/dupont_private.pem \
  -out /tmp/dupont_cert.pem -days ${VALIDITY_DAYS} -nodes \
  -subj "/CN=Fromagerie Dupont/O=Dupont SA/C=FR/emailAddress=edi@dupont.fr" \
  > /dev/null 2>&1
echo -e "${GREEN}✓${NC} Certificat Dupont généré"

# Step 2: Generate Carrefour simulated certificate (for testing)
echo -e "\n${GREEN}[2/4]${NC} Génération certificat Carrefour (partenaire de test)..."
openssl req -x509 -newkey rsa:2048 -keyout /tmp/carrefour_private.pem \
  -out /tmp/carrefour_cert.pem -days ${VALIDITY_DAYS} -nodes \
  -subj "/CN=Carrefour EDI/O=Carrefour SA/C=FR/emailAddress=edi@carrefour.fr" \
  > /dev/null 2>&1
echo -e "${GREEN}✓${NC} Certificat Carrefour généré"

# Step 3: Import into Java KeyStore
echo -e "\n${GREEN}[3/4]${NC} Import dans Java KeyStore (${KS_PATH})..."

# Convert to PKCS12 for import
openssl pkcs12 -export -in /tmp/dupont_cert.pem -inkey /tmp/dupont_private.pem \
  -out /tmp/dupont.p12 -name dupont -passout pass:${KS_PASSWORD} \
  > /dev/null 2>&1

# Create KeyStore and import Dupont cert
keytool -importkeystore \
  -srckeystore /tmp/dupont.p12 -srcstoretype PKCS12 \
  -srcstorepass ${KS_PASSWORD} \
  -destkeystore "${KS_PATH}" -deststorepass ${KS_PASSWORD} \
  -noprompt > /dev/null 2>&1

# Import Carrefour public cert
keytool -importcert \
  -keystore "${KS_PATH}" -storepass ${KS_PASSWORD} \
  -alias carrefour -file /tmp/carrefour_cert.pem \
  -noprompt > /dev/null 2>&1

echo -e "${GREEN}✓${NC} Certificats importés dans KeyStore"

# Step 4: Cleanup + setup
echo -e "\n${GREEN}[4/4]${NC} Nettoyage fichiers temporaires..."
rm -f /tmp/dupont_private.pem /tmp/carrefour_private.pem /tmp/dupont.p12

# Copy public cert for partner exchange (simulated)
cp /tmp/carrefour_cert.pem "$(pwd)/carrefour_cert_public.pem" 2>/dev/null || true

echo -e "${GREEN}✓${NC} Nettoyage terminé"

# Summary
echo -e "\n${GREEN}═══════════════════════════════════════════════════════════════${NC}"
echo -e "${GREEN}✓ Setup certificates terminé avec succès!${NC}"
echo -e "${GREEN}═══════════════════════════════════════════════════════════════${NC}\n"

echo -e "KeyStore généré          : ${KS_PATH}"
echo -e "Alias PRIVÉ (Dupont)     : ${GREEN}dupont${NC}"
echo -e "Alias PUBLIC (Carrefour) : ${GREEN}carrefour${NC}"
echo -e "Password KeyStore        : ${YELLOW}${KS_PASSWORD}${NC}"
echo -e "Validité                 : ${VALIDITY_DAYS} jours\n"

echo -e "${YELLOW}⚠️  ATTENTION${NC}"
echo -e "  • Ces certificats sont AUTO-SIGNÉS — ${RED}usage DEV seulement${NC}"
echo -e "  • En production, utiliser certificats CA reconnue"
echo -e "  • Le mot de passe est stocké en ${GREEN}.env${NC} (EDI_KS_PASSWORD)"
echo -e "  • Ne jamais commiter le KeyStore sur Git"
echo -e ""
echo -e "${GREEN}✓${NC} Prêt pour développement/tests !\n"

# Export variables for next use
export EDI_KS_PATH="${KS_PATH}"
export EDI_KS_PASSWORD="${KS_PASSWORD}"
