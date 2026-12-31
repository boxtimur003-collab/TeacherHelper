package ru.teacher.helper

import java.io.File

fun main(args: Array<String>) {
    if (args.isNotEmpty()) {
        val text = File(args.single()).readText()
        print(OcrColumnPreview.twoNumberedBlocks(text) ?: "")
        return
    }
    val raw = "1. Один    2. Два\nЛевый  текст    Правый текст\nСтрока три    Строка четыре"
    check(OcrColumnPreview.twoNumberedBlocks(raw) == "1. Один\nЛевый  текст\nСтрока три\n\n2. Два\nПравый текст\nСтрока четыре")
    check(OcrColumnPreview.twoNumberedBlocks("1. Один\n2. Два\nТретье") == null)
    check(OcrColumnPreview.twoNumberedBlocks("Имя    Признак\nДом    предмет\nСиний    цвет") == null)
    check(OcrColumnPreview.twoNumberedBlocks("1. Один    2. Два\nЛевый    текст    Правый текст\nСтрока три    Строка четыре") == null)
    check(OcrColumnPreview.twoNumberedBlocks(raw.replace("2. Два","3. Два")) == null)
    check(OcrColumnPreview.twoNumberedBlocks(raw.substringBeforeLast('\n')) == null)
    println("Optional two-numbered-block preview: PASS")
}
