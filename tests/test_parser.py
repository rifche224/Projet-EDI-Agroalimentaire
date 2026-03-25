import sys
import pytest
sys.path.insert(0, '..')

from parser import EdifactParser, OrdersMessage
from pathlib import Path

@pytest.fixture
def parser():
    return EdifactParser()

@pytest.fixture
def valid_edi():
    return Path('../tests/fixtures/ORDERS_valid.edi').read_text()

def test_parse_valid(parser, valid_edi):
    result = parser.parse(valid_edi)
    assert isinstance(result, OrdersMessage)
    assert result.num_cmd == 'CMD-2024-00123'
    assert len(result.lines) == 2
    assert result.lines[0].gtin == '3760123456789'
    assert result.lines[0].qty == 100

def test_parse_invalid(parser):
    invalid = 'INVALID EDI'
    result = parser.parse(invalid)
    assert result is None
    assert len(parser.errors) > 0

if __name__ == '__main__':
    pytest.main(['-v'])


