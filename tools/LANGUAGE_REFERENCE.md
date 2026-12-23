# Мультитул: словари и справочник

Мультитул работает офлайн, не вызывает `Agent`, `LocalAi` или сетевой поиск.
Распознавание фото и первых пяти страниц PDF: существующий Tesseract; результат
попадает в редактируемое поле, после чего пользователь вручную запускает проверку.
Словарный анализ: существующие `Dict`, `Analyzer`, `Solver`, `Tasks`.
Подмена слова применяется к совпадающим токенам, не к произвольной подстроке.

В справочнике `LanguageReference.kt` 24 коротких авторских статьи (11
орфографических и 13 пунктуационных), с собственными примерами. Основание:
* [Правила русской орфографии и пунктуации (1956), издание «Грамоты.ру» с комментариями](https://gramota.ru/biblioteka/spravochniki/pravila-russkoj-orfografii-i-punktuacii)
* [Безударные гласные в приставках, академический справочник](https://gramota.ru/biblioteka/spravochniki/pravila-russkoy-orfografii-i-punktuatsii/bezudarnye-glasnye-v-pristavkakh)
* [Вводные слова и сочетания, справочник по пунктуации](https://gramota.ru/biblioteka/spravochniki/spravochnik-po-punktuatsii/prilozhenie-2-vvodnye-slova-i-sochetaniya)
* [Запятая](https://gramota.ru/biblioteka/spravochniki/pravila-russkoj-orfografii-i-punktuacii/zapyataya)
* [Обстоятельственные обороты](https://gramota.ru/biblioteka/spravochniki/pravila-russkoj-orfografii-i-punktuacii/zapyatye-pri-obstoyatelstvennyh-oborotah)

Это не официальный полный словарь и не синтаксический анализатор. Контекстный
режим «Запятые» ищет сочетания по границам слов, показывает место в тексте и
соответствующее правило, не расставляет знаки автоматически. Найденное сочетание
не означает наличие ошибки, а отсутствие совпадений не гарантирует правильность.
В режиме решения некоторые задания поддерживаются лишь частично (см. Tasks).
Существующие словарные ресурсы OpenRussian/OpenCorpora/FrequencyWords сохраняются.

Старый `chats.json` доступен для чтения в разделе «История»; он не изменяется и не
используется ИИ автоматически. Старые ответы сохранены как архив; пользователь
может добавить исходный текст в рабочий лист.

Хост-тест:
```sh
kotlinc app/src/main/java/ru/teacher/helper/LanguageReference.kt \
  tests/reference/LanguageReferenceTest.kt -include-runtime -d /tmp/reference.jar
java -jar /tmp/reference.jar
```

Тест охватывает уникальность статей, фильтрацию по разделам, поиск, нормализацию
ё/е и регистра, полные слова, перекрывающиеся фразы, повторения и переносы строк.
Камеру и экран Compose следует проверить на Android-устройстве.
