#!/usr/bin/env python3
"""Run the actual pure Java import helper against synthetic data; no Android or external files."""
import pathlib
import subprocess
import sys
import tempfile

root=pathlib.Path(__file__).resolve().parents[2]
src=root/'app/src/main/java/ru/teacher/helper'
screen=(src/'MultitoolScreen.kt').read_text(encoding='utf-8')
assert 'DraftImport.readBounded(reader, DRAFT_LIMIT)' in screen
assert 'val got: String? = withContext(Dispatchers.IO)' in screen
assert 'if (got == null) showImportLimit(' in screen
assert 'else if (appendDraft(got)) {' in screen
assert 'type == "application/pdf" -> Ocr.runPdf(context, uri, { status = it })' in screen
assert 'else -> Ocr.run(context, uri) { status = it }' in screen
append=screen.split('fun appendDraft(value: String): Boolean {',1)[1].split('fun insertAtSelection(',1)[0]
assert append.index('if (next == null)')<append.index('return false',append.index('if (next == null)'))<append.index('replaceDraft(next)')
assert 'field =' not in append and 'report =' not in append
assert 'importLimitNotice?.let { message ->' in screen and 'onDismissRequest = { importLimitNotice = null }' in screen
part=screen.split('fun import(uri: Uri, photoFile: File? = null)',1)[1].split('val doc = ',1)[0]
assert 'catch (e: CancellationException) {\n                throw e' in part and 'photoFile?.delete()' in part
source=(src/'DraftImport.java').read_text(encoding='utf-8')
# Java source launcher compiles and executes the original helper's full class text
# in one temporary source unit, with the test class declared first.
at=source.index('/** Bounded')
tests=r'''
class DraftImportHost {
    static int checks=0;
    static final int LIMIT=12000;
    static void same(Object expected,Object actual,String detail) {
        if (!java.util.Objects.equals(expected,actual)) throw new AssertionError(detail);
        checks++;
        System.out.println("PASS "+detail);
    }
    static String read(String s) throws Exception {
        return DraftImport.readBounded(new java.io.StringReader(s),LIMIT);
    }
    static class ShortReader extends java.io.Reader {
        final String text; int n=0, reads=0;
        ShortReader(String text){this.text=text;}
        public int read(char[] out,int off,int len) {
            if(n>=text.length())return -1;
            // Deliberately return bounded short chunks.
            int k=Math.min(Math.min(len,3), text.length()-n);
            text.getChars(n,n+k,out,off);n+=k;reads++;return k;
        }
        public void close(){}
    }
    public static void main(String[] args) throws Exception {
        String a="а".repeat(11999);
        String b=a+"б";
        same(a,read(a),"11999 chars");
        same(b,read(b),"12000 chars");
        same(null,read(b+"в"),"12001 chars rejected");
        same(null,read(b+" "),"12001 whitespace rejected before trim");
        same(null,read(b+" "+"дальше"),"baseline silently omitted tail after whitespace, now rejected");
        same(null,read(" ".repeat(12001)),"oversize whitespace explicit rejection");
        same("",read(""),"empty input");
        same("А\nБ\t",read("А\nБ\t"),"read preserves whitespace and order");
        ShortReader valid=new ShortReader(b);
        same(b,DraftImport.readBounded(valid,LIMIT),"short Reader chunks exact limit");
        ShortReader large=new ShortReader(b+" "+"дальше");
        same(null,DraftImport.readBounded(large,LIMIT),"short Reader overflow");
        same(12001,large.n,"reader bound: consumes at most LIMIT+1 without scanning the tail");
        same("А  \n\nБ",DraftImport.append("А  "," \tБ\u00a0",LIMIT),"preserves prior trailing whitespace; trims incoming only");
        same("\t\n\nБ",DraftImport.append("\t","Б",LIMIT),"preserves whitespace-only existing draft");
        same(b,DraftImport.append("",b,LIMIT),"empty draft fits exact boundary");
        same(null,DraftImport.append("",b+"в",LIMIT),"single over-limit OCR/PDF text rejected");
        same(a.substring(0,11997)+"\n\nБ",DraftImport.append(a.substring(0,11997),"Б",LIMIT),"combined exact 12000 chars");
        same(null,DraftImport.append(a.substring(0,11998),"Б",LIMIT),"combined 12001 chars rejected");
        String old="А".repeat(12000);
        same(null,DraftImport.append(old,"Б",LIMIT),"full existing draft rejects import");
        same("А".repeat(12000),old,"original full draft remains unchanged");
        String sequential=DraftImport.append("Первая","Вторая",LIMIT);
        same("Первая\n\nВторая\n\nТретья",DraftImport.append(sequential,"Третья",LIMIT),"ordinary import order");
        same("Черновик",DraftImport.append("Черновик"," \t\n",LIMIT),"blank import leaves original");
        try {
            DraftImport.readBounded(new java.io.Reader(){
                public int read(char[] out,int off,int len)throws java.io.IOException{throw new java.io.IOException("synthetic read failure");}
                public void close(){}
            },LIMIT);
            throw new AssertionError("Reader error swallowed");
        } catch(java.io.IOException expected){same("synthetic read failure",expected.getMessage(),"Reader errors propagate");}
        System.out.println("ACTUAL DRAFT IMPORT HOST PASS "+checks+" checks");
    }
}
'''
with tempfile.TemporaryDirectory() as d:
    host=pathlib.Path(d)/'ru/teacher/helper/DraftImportHost.java'
    host.parent.mkdir(parents=True)
    host.write_text(source[:at]+tests+source[at:],encoding='utf-8')
    subprocess.run(['java',str(host)],check=True)
print("PASS Kotlin integration source contracts: no mutation on rejection, OCR/PDF/cancellation routes unchanged")
