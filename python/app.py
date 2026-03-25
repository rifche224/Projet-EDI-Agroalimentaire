'''
Flask App + File Watcher — EDI Pipeline Phase 1
Watch /tmp/incoming/*.edi → parser → DB stub → queue ORDRSP
'''

import os
import time
import logging
from pathlib import Path
from flask import Flask, jsonify
from apscheduler.schedulers.background import BackgroundScheduler

from parser import EdifactParser
from . import __version__

app = Flask(__name__)
parser = EdifactParser()
INCOMING_DIR = Path('/tmp/incoming')
DB_PATH = 'sqlite:///edi.db'  # Stub, prod psql

log = logging.getLogger(__name__)
log.setLevel(logging.INFO)

scheduler = BackgroundScheduler()
scheduler.start()

def process_incoming():
    '''Poll new .edi files, parse → log/DB.'''
    if not INCOMING_DIR.exists():
        return

    for edi_file in INCOMING_DIR.glob('*.edi'):
        try:
            content = edi_file.read_text()
            order = parser.parse(content)
            if order:
                log.info(f'✅ Processed {order.num_cmd}: {len(order.lines)} lines')
                # TODO DB insert + generate ORDRSP
                edi_file.unlink()  # Archive after success
            else:
                log.error(f'❌ Parse fail {edi_file}: {parser.errors}')
        except Exception as e:
            log.error(f'Process error {edi_file}: {e}')

@app.route('/health')
def health():
    return jsonify({'status': 'OK', 'version': __version__})

@app.route('/process/<uuid>')
def manual_process(uuid):
    '''Manual trigger from Java notify.'''
    process_incoming()
    return jsonify({'status': 'queued'})

@app.route('/stats')
def stats():
    return jsonify({'processed': 0, 'errors': len(parser.errors)})

if __name__ == '__main__':
    log.info('Starting EDI Pipeline v%s', __version__)
    app.run(debug=True, port=5000)

