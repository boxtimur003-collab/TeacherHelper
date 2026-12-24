package ru.teacher.helper

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Versioned, compact prepared exam bank. Not Java serialization. */
internal object ExamSnapshot {
    private const val MAGIC=0x54484231 // THB1
    private fun DataOutputStream.writeStrings(values:List<String>){writeInt(values.size);values.forEach{writeUTF(it)}}
    private fun DataInputStream.readStrings():List<String>{val n=readInt();require(n in 0..100);return List(n){readUTF()}}
    fun write(questions:List<ExamQuestion>,stream:OutputStream){
        DataOutputStream(GZIPOutputStream(stream)).use{out->
            out.writeInt(MAGIC);out.writeInt(questions.size)
            questions.forEach{q->
                out.writeUTF(q.id);out.writeUTF(q.exam.name);out.writeInt(q.number)
                out.writeUTF(q.prompt);out.writeStrings(q.options);out.writeUTF(q.answer);out.writeUTF(q.note)
                out.writeBoolean(q.multi);out.writeStrings(q.alternatives);out.writeBoolean(q.ordered)
                out.writeBoolean(q.passageId!=null);q.passageId?.let(out::writeUTF)
            }
        }
    }
    fun read(stream:InputStream):List<ExamQuestion>{
        DataInputStream(GZIPInputStream(stream)).use{inp->
            require(inp.readInt()==MAGIC)
            val n=inp.readInt().also{require(it in 1..15000)}
            val questions=List(n){
                ExamQuestion(inp.readUTF(),ExamKind.valueOf(inp.readUTF()),inp.readInt(),inp.readUTF(),
                    inp.readStrings(),inp.readUTF(),inp.readUTF(),inp.readBoolean(),inp.readStrings(),inp.readBoolean(),
                    if(inp.readBoolean())inp.readUTF()else null)
            }
            require(questions.map{it.id}.distinct().size==questions.size)
            require(inp.read()==-1)
            return questions
        }
    }
}
