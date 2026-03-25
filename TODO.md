# TODO Phase 1 Completion - EDI Gateway
Status: In Progress | Senior Dev: BLACKBOXAI

## Steps (priorisé Python parser → Java crypto → DB → Tests)

### 1. [✅] Python Pipeline (parser + app)
   - `python/parser.py`: lxml/Pydantic parse/validate.
   - `python/app.py`: Flask /health/stats + APScheduler poll /tmp/incoming → process.
   - `tests/test_parser.py`: Pytest valid/invalid.
   - Fixture ORDERS_valid.edi.
   - Run: `pip install -r requirements.txt && flask run python/app.py`


### 2. [ ] Java S/MIME Crypto
   - Edit `java/src/main/java/fr/dupont/edi/As2Gateway.java`: Impl decrypt/verify CMS BouncyCastle.
   - Update tests.

### 3. [ ] DB Schema
   - Create `sql/schema.sql`: messages_edi + lignes + erreurs per spec.

### 4. [ ] Integration & Tests
   - `python/app.py` Flask watcher.
   - `tests/test_parser.py`.
   - E2E.


### 5. [ ] Polish
   - .env.example, README update, mvn/pytest clean.

Next: Step 1 Python parser.

