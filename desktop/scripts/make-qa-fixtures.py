"""Synthetic, non-personal fixtures shared by desktop and Android regression QA."""
from pathlib import Path
import json, struct, zipfile, sys, shutil
r=Path(sys.argv[1]); r.mkdir(parents=True,exist_ok=True)
def archive(name, entries):
    with zipfile.ZipFile(r/name,'w',zipfile.ZIP_DEFLATED) as z:
        for p,v in entries.items(): z.writestr(p,v)
text='FILNIO QA 日本語 café 😀\nSecond line\n'
(r/'sample.txt').write_text(text,encoding='utf-8')
(r/'sample.html').write_text('<html><body><h1>FILNIO HTML QA</h1><p>日本語</p></body></html>',encoding='utf-8')
(r/'sample.json').write_text(json.dumps({'label':text},ensure_ascii=False),encoding='utf-8')
(r/'empty.txt').write_bytes(b'')
office={'docx':('word/document.xml','<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body><w:p><w:r><w:t>FILNIO DOCX 日本語</w:t></w:r></w:p></w:body></w:document>'),
 'xlsx':('xl/worksheets/sheet1.xml','<worksheet><sheetData><row><c t="inlineStr"><is><t>FILNIO XLSX 日本語</t></is></c></row></sheetData></worksheet>'),
 'pptx':('ppt/slides/slide1.xml','<slide><t>FILNIO PPTX 日本語</t></slide>')}
for ext,(p,v) in office.items(): archive('sample.'+ext,{p:v})
for ext in ['odt','ods','odp']: archive('sample.'+ext,{'content.xml':'<document><p>FILNIO '+ext.upper()+' 日本語</p></document>'})
archive('utf8-boundary.docx',{'word/document.xml':'<doc>'+('a'*4089)+'日本語😀境界</doc>'})
archive('sample.epub',{'mimetype':'application/epub+zip','META-INF/container.xml':'<container><rootfiles><rootfile full-path="OEBPS/book.opf"/></rootfiles></container>',
 'OEBPS/book.opf':'<package><manifest><item id="first" href="z.xhtml" media-type="application/xhtml+xml"/><item id="second" href="a.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="first"/><itemref idref="second"/></spine></package>',
 'OEBPS/z.xhtml':'<html><head><title>First chapter</title></head><body><h1>FIRST 日本語</h1></body></html>',
 'OEBPS/a.xhtml':'<html><head><title>Second chapter</title></head><body><h1>SECOND 日本語</h1></body></html>'})
archive('sample.zip',{'nested/日本語.txt':text,'empty.txt':''})
archive('unsafe.zip',{'../escaped.txt':'must never escape'})
archive('sample.cbz',{'001.txt':text})
archive('sample.jar',{'META-INF/MANIFEST.MF':'Manifest-Version: 1.0\n'})
(r/'broken.zip').write_bytes(b'PK invalid fixture')
(r/'unsupported.7z').write_bytes(b'unsupported-fixture-not-a-real-archive')
(r/'unknown.bin').write_bytes(bytes(range(256)))
(r/'sample.blend').write_bytes(b'BLENDER-v304 synthetic unsupported fixture')
(r/'missing-preview.R3D').write_bytes(b'synthetic metadata-only test; not a real RED recording')
# Minimal valid two-page PDF, with explicit xref offsets.
objects=[b'<< /Type /Catalog /Pages 2 0 R >>',b'<< /Type /Pages /Kids [3 0 R 5 0 R] /Count 2 >>',
 b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 300] /Resources << /Font << /F1 7 0 R >> >> /Contents 4 0 R >>',b'',
 b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 300] /Resources << /Font << /F1 7 0 R >> >> /Contents 6 0 R >>',b'',
 b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>']
for index,page in [(3,1),(5,2)]:
    data=f'BT /F1 24 Tf 40 150 Td (FILNIO PDF PAGE {page}) Tj ET'.encode()
    objects[index]=b'<< /Length '+str(len(data)).encode()+b' >>\nstream\n'+data+b'\nendstream'
pdf=bytearray(b'%PDF-1.4\n'); offsets=[0]
for i,obj in enumerate(objects,1): offsets.append(len(pdf));pdf+=f'{i} 0 obj\n'.encode()+obj+b'\nendobj\n'
xref=len(pdf);pdf+=f'xref\n0 {len(offsets)}\n0000000000 65535 f \n'.encode()
for off in offsets[1:]:pdf+=f'{off:010d} 00000 n \n'.encode()
pdf+=f'trailer\n<< /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n'.encode();(r/'sample.pdf').write_bytes(pdf)
# Valid glTF 2.0 triangle, embedded binary, no external resources.
binary=struct.pack('<9f',-1,-1,0,1,-1,0,0,1,0)
g={'asset':{'version':'2.0'},'scene':0,'scenes':[{'nodes':[0]}],'nodes':[{'mesh':0}],
 'meshes':[{'primitives':[{'attributes':{'POSITION':0},'material':0}]}],
 'materials':[{'doubleSided':True,'pbrMetallicRoughness':{'baseColorFactor':[0.2,0.7,1,1],'metallicFactor':0,'roughnessFactor':1}}],
 'buffers':[{'byteLength':len(binary)}],'bufferViews':[{'buffer':0,'byteOffset':0,'byteLength':len(binary),'target':34962}],
 'accessors':[{'bufferView':0,'componentType':5126,'count':3,'type':'VEC3','min':[-1,-1,0],'max':[1,1,0]}]}
j=json.dumps(g).encode();j+=b' '*((-len(j))%4)
glb=struct.pack('<III',0x46546c67,2,12+8+len(j)+8+len(binary))+struct.pack('<II',len(j),0x4e4f534a)+j+struct.pack('<II',len(binary),0x004e4942)+binary
(r/'triangle.glb').write_bytes(glb)
print('Created',len(list(r.iterdir())),'synthetic fixtures')
