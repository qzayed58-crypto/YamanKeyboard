package com.yaman.keyboard.ime

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChinesePinyinBinaryReaderTest {
    @Test fun readsRecordsByPrecomputedOffsetsAndParsesPostingsWithoutScanningRecords() {
        val wordA="你".toByteArray(); val readA="ni3".toByteArray(); val wordB="你好".toByteArray(); val readB="ni3 hao3".toByteArray()
        val metadataSize=(26+676)*4+8; val offsetsPos=32; val metadataPos=offsetsPos+12; val recordsPos=metadataPos+metadataSize
        val size=recordsPos+4+wordA.size+readA.size+4+wordB.size+readB.size
        val bytes=ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
        bytes.putInt(0x59435058).putInt(2).putInt(2).putInt(offsetsPos).putInt(metadataPos).putInt(recordsPos).putInt(metadataSize).putInt(size-recordsPos)
        val second=recordsPos+4+wordA.size+readA.size; bytes.putInt(recordsPos).putInt(second).putInt(size)
        repeat(26+676){bytes.putInt(0)}; bytes.putInt(0).putInt(0)
        bytes.putShort(wordA.size.toShort()).putShort(readA.size.toShort()).put(wordA).put(readA)
        bytes.putShort(wordB.size.toShort()).putShort(readB.size.toShort()).put(wordB).put(readB); bytes.position(0)
        val reader=ChinesePinyinBinaryReader.fromBuffer(bytes)
        assertEquals(ChinesePinyinBinaryReader.Record("你","ni3"),reader.next())
        assertEquals(ChinesePinyinBinaryReader.Record("你好","ni3 hao3"),reader.next())
        assertNull("reader must stop at declared count",reader.next())
    }

}
