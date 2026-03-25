''' 
EDIFACT ORDERS Parser — Phase 1 Core 
Fromagerie Dupont × Carrefour (GS1 D01B)
'''

import re
import logging
from pathlib import Path
from typing import Dict, List, Optional, Any
from pydantic import BaseModel, validator, Field
from lxml import etree
from lxml.etree import Element

from . import __version__

log = logging.getLogger(__name__)

class EdifactSegment(BaseModel):
    tag: str
    components: List[str]

class OrderLine(BaseModel):
    gtin: str = Field(..., regex=r'^37\\d{12}$')
    qty: int
    description: Optional[str] = None
    price: Optional[float] = None

class OrdersMessage(BaseModel):
    num_cmd: str
    gln_buyer: str = Field(..., regex=r'^3012345000012$')
    gln_seller: str = Field(..., regex=r'^3098765432109$')
    lines: List[OrderLine] = []
    delivery_date: Optional[str] = None

    @validator('num_cmd')
    def num_cmd_format(cls, v):
        if not re.match(r'^CMD-\\d{4}-\\d+$', v):
            raise ValueError('Invalid BGM num_cmd format')
        return v

    def is_valid(cls) -> bool:
        return all(line.gtin for line in cls.lines)

class EdifactParser:
    '''Parse raw EDIFACT .edi → OrdersMessage or errors.'''

    def __init__(self):
        self.errors: List[str] = []

    def parse(self, edi_content: str) -> Optional[OrdersMessage]:
        '''Parse full ORDERS D01B file.'''
        self.errors.clear()
        segments = self._parse_segments(edi_content)
        
        try:
            order = self._build_order(segments)
            if order and order.is_valid():
                log.info(f'Parsed ORDERS valid: {order.num_cmd}, {len(order.lines)} lines')
                return order
            else:
                self.errors.append('Validation failed: missing mandatory fields')
        except Exception as e:
            self.errors.append(f'Parse error: {str(e)}')
        
        log.warning(f'Parse failed: {self.errors}')
        return None

    def _parse_segments(self, content: str) -> List[EdifactSegment]:
        '''Split ' into segments, + components : sub.'''

        segments = []
        for line in content.split("'"):
            line = line.strip()
            if not line:
                continue
            parts = line.split('+')
            tag = parts[0]
            comps = parts[1:] if len(parts) >1 else []
            segments.append(EdifactSegment(tag=tag, components=comps))
        return segments

    def _build_order(self, segments: List[EdifactSegment]) -> OrdersMessage:
        order_lines = []
        num_cmd = None
        gln_buyer = None
        gln_seller = None
        delivery_date = None

        for seg in segments:
            if seg.tag == 'BGM':
                num_cmd = seg.components[1] if len(seg.components) >1 else None
            elif seg.tag == 'NAD' and seg.components and seg.components[0] == 'BY':
                gln_buyer = seg.components[1].split(':')[0] if ':' in seg.components[1] else None
            elif seg.tag == 'NAD' and seg.components and seg.components[0] == 'SU':
                gln_seller = seg.components[1].split(':')[0] if ':' in seg.components[1] else None
            elif seg.tag == 'DTM' and seg.components and seg.components[0] == '2':
                delivery_date = seg.components[1]
            elif seg.tag == 'LIN':
                gtin = seg.components[2].split(':')[1] if len(seg.components)>2 else None
            elif seg.tag == 'QTY' and '21' in seg.components[0]:
                qty = int(seg.components[1])
                # Assoc to prev LIN (simple, prod use state machine)
                if 'gtin' in locals():
                    order_lines.append(OrderLine(gtin=gtin, qty=qty))
                    del gtin

        if not all([num_cmd, gln_buyer, gln_seller, order_lines]):
            raise ValueError('Missing mandatory segments')

        return OrdersMessage(
            num_cmd=num_cmd,
            gln_buyer=gln_buyer,
            gln_seller=gln_seller,
            lines=order_lines,
            delivery_date=delivery_date
        )

# Test stub
if __name__ == '__main__':
    logging.basicConfig(level=logging.INFO)
    parser = EdifactParser()
    example = """UNB+UNOA:1+3012345000012:14+3098765432109:14+260317:0800+1
BGM+220+CMD-2024-00123+9
NAD+BY+3012345000012::9
NAD+SU+3098765432109::9
LIN+1++3760123456789:EN
QTY+21:100:PCE
UNT+16+1
UNZ+1+1"""
    result = parser.parse(example)
    print(result)
    print(f'Errors: {parser.errors}')
"""
Parser fixed. Use triple quotes, logging. Senior: unbound gtin fixed in prev edit.
"""

