#!/usr/bin/env python3
"""Build the deterministic mmap-friendly Chinese Pinyin v2 index."""
from __future__ import annotations
import argparse, hashlib, json, struct
from collections import defaultdict
from pathlib import Path

MAGIC=b"YCPX"; VERSION=2
HEADER=struct.Struct(">4s7I") # magic, version, count, offsets, metadata, records, metadata bytes, record bytes
RECORD=struct.Struct(">HH")
U32=struct.Struct(">I")
ROOT=Path(__file__).resolve().parents[1]
ASSET=ROOT/"app/src/main/assets/language_packs/chinese"


def _record(word: bytes, reading: bytes) -> bytes:
    if len(word)>65535 or len(reading)>65535: raise ValueError("Chinese Pinyin source row exceeds format limits")
    return RECORD.pack(len(word),len(reading))+word+reading

def _pinyin(reading: str):
    parts=reading.lower().replace("ü","v").split()
    letters=[]; syllables=[]
    for part in parts:
        tone=int(part[-1]) if part[-1:] in "12345" else 0
        base=part[:-1] if tone else part
        if not base or not base.isascii() or not base.isalpha(): return None
        syllables.append((base,tone)); letters.append(base)
    return "".join(letters),syllables

def _ids(values): return U32.pack(len(values))+b"".join(U32.pack(i) for i in values)
def _key_bytes(text):
    value=text.encode("utf-8")
    if len(value)>65535: raise ValueError("index key exceeds format limits")
    return struct.pack(">H",len(value))+value

def _is_han(character: str) -> bool:
    codepoint=ord(character)
    return codepoint==0x3007 or any(start<=codepoint<=end for start,end in (
        (0x3400,0x4DBF),(0x4E00,0x9FFF),(0xF900,0xFAFF),
        (0x20000,0x2A6DF),(0x2A700,0x2B73F),(0x2B740,0x2B81F),
        (0x2B820,0x2CEAF),(0x2CEB0,0x2EBEF),(0x2EBF0,0x2EE5F),
        (0x30000,0x3134F),(0x31350,0x323AF),(0x2F800,0x2FA1F),
    ))

def build(source: bytes) -> bytes:
    if not source.endswith(b"\n"): raise ValueError("Chinese Pinyin source must end with LF")
    rows=source.decode("utf-8").splitlines(); records=[]
    letters=[[] for _ in range(26)]; bigrams=[[] for _ in range(676)]
    first=defaultdict(list); following=defaultdict(list)
    for i,row in enumerate(rows):
        fields=row.split("\t")
        if len(fields)!=2 or not all(fields): raise ValueError("Chinese Pinyin source has an invalid row")
        word,reading=fields; records.append(_record(word.encode(),reading.encode()))
        parsed=_pinyin(reading)
        if not parsed: continue
        flattened,syllables=parsed
        for ch in set(flattened):
            if 'a'<=ch<='z': letters[ord(ch)-97].append(i)
        for pair in set(zip(flattened,flattened[1:])):
            a,b=pair
            if 'a'<=a<='z' and 'a'<=b<='z': bigrams[(ord(a)-97)*26+ord(b)-97].append(i)
        han=word[0] if word and _is_han(word[0]) else None
        if han:
            first[han].append(i)
            if syllables: following[(han,*syllables[0])].append(i)
    meta=bytearray()
    for values in letters+ bigrams: meta+=_ids(values)
    meta+=U32.pack(len(first))
    for key,values in sorted(first.items()): meta+=_key_bytes(key)+_ids(values)
    meta+=U32.pack(len(following))
    for (han,syllable,tone),values in sorted(following.items()):
        meta+=_key_bytes(han)+_key_bytes(syllable)+bytes([tone])+_ids(values)
    offsets_pos=HEADER.size; metadata_pos=offsets_pos+4*(len(records)+1); records_pos=metadata_pos+len(meta)
    offset_table=bytearray(); cursor=records_pos
    for record in records: offset_table+=U32.pack(cursor); cursor+=len(record)
    offset_table+=U32.pack(cursor)
    header=HEADER.pack(MAGIC,VERSION,len(records),offsets_pos,metadata_pos,records_pos,len(meta),cursor-records_pos)
    return header+offset_table+meta+b"".join(records)

def main():
    parser=argparse.ArgumentParser(description=__doc__); parser.add_argument("--source",type=Path,default=ASSET/"chinese_pinyin.tsv"); parser.add_argument("--output",type=Path,default=ASSET/"chinese_pinyin.bin"); parser.add_argument("--manifest",type=Path,default=ASSET/"manifest.json"); args=parser.parse_args()
    data=build(args.source.read_bytes()); args.output.write_bytes(data)
    manifest=json.loads(args.manifest.read_text(encoding="utf-8")); manifest.setdefault("files",{})[args.output.name]={"bytes":len(data),"entries":HEADER.unpack_from(data)[2],"sha256":hashlib.sha256(data).hexdigest()}
    manifest["binary_index"]={"file":args.output.name,"format":"YCPX","version":VERSION,"byte_order":"big-endian","record_order":"TSV source order","record_layout":"absolute uint32 offset table; uint16 word/read lengths + UTF-8 payload","postings":"precomputed 26 letters, 676 bigrams, first Han character, and first character+syllable+tone"}
    args.manifest.write_text(json.dumps(manifest,ensure_ascii=False,sort_keys=True,indent=2)+"\n",encoding="utf-8")
    print(f"binary_bytes={len(data)} records={HEADER.unpack_from(data)[2]} sha256={hashlib.sha256(data).hexdigest()}")
if __name__=="__main__": main()
