# RepairDesk — приём устройств в ремонт

REST API мастерской на **JDK 25, Maven и Spring Boot 4.0.5**. Сотрудник принимает устройство, назначает мастера, записывает результат работы и выдаёт устройство. Мастерская видит очередь, просрочки и отчёт в CSV.

Для защиты подготовлены [запросы для IntelliJ IDEA](demo.http) и [разбор кода с вопросами](DEFENSE.md). Все команды ниже выполняются из папки `repairdesk`.

## 1. Сборка и запуск

Нужны JDK 25 без preview-функций и Maven 3.9.x. При первой сборке Maven скачает зависимости. База данных и дополнительные сервисы не требуются.

В PowerShell проверьте `mvn -v`. Если он показывает другую Java, укажите установленную JDK 25 в текущем терминале. На компьютере автора путь такой:

```powershell
$env:JAVA_HOME = "$HOME\.jdks\jdk-25.0.5.1"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
mvn -v
```

```powershell
mvn clean verify
java -jar target/repairdesk-1.0.0.jar
```

`mvn verify` запускает все обязательные тесты и собирает исполняемый JAR. Для запуска только тестов используйте `mvn test`, для запуска из исходников — `mvn spring-boot:run`. Когда появится строка `Started RepairDeskApplication`, откройте [очередь заявок](http://localhost:8080/tickets). Для остановки нажмите Ctrl+C.

## 2. Что есть при запуске

Мастера с ID **1** и **2** заданы в `InMemoryTechnicianRepository`. Класс `DemoData` создаёт три заявки через те же методы сервиса, которые вызывает контроллер.

| ID | Устройство | Приоритет | Статус | Мастер |
|---|---|---|---|---|
| 1 | Ноутбук Lenovo | NORMAL | RECEIVED | можно назначить |
| 2 | Телефон Samsung | URGENT | IN_PROGRESS | 1 |
| 3 | Принтер Canon | NORMAL | READY | 2 |

Хранилище работает в памяти одного процесса. После перезапуска останутся только заново созданные демоданные. Уже опубликованный CSV лежит на диске до следующей выгрузки.

## 3. Демонстрация от приёма до выдачи

При работающем сервере выполните запросы из [demo.http](demo.http) сверху вниз или откройте второе окно **PowerShell 7** в папке проекта и выполните команды ниже. Параметр `-NoProxy` нужен, чтобы локальные запросы шли напрямую. Идентификатор берётся из ответа, поэтому пример можно повторять.

```powershell
$base = 'http://127.0.0.1:8080'
$json = 'application/json; charset=utf-8'
$body = '{"deviceName":"Планшет","issueDescription":"Не заряжается","priority":"URGENT"}'
$ticket = Invoke-RestMethod -NoProxy -Uri "$base/tickets" -Method Post -ContentType $json -Body $body
$ticket
$url = "$base/tickets/$($ticket.id)"
Invoke-RestMethod -NoProxy -Uri "$base/tickets?status=RECEIVED&priority=URGENT"

Invoke-RestMethod -NoProxy -Uri "$url/status" -Method Patch -ContentType $json -Body '{"status":"IN_PROGRESS","technicianId":1}'

# Ожидаем отказ при повторном назначении
try {
    Invoke-RestMethod -NoProxy -Uri "$url/status" -Method Patch -ContentType $json -Body '{"status":"IN_PROGRESS","technicianId":2}'
} catch {
    [int]$_.Exception.Response.StatusCode
    $_.ErrorDetails.Message
}

Invoke-RestMethod -NoProxy -Uri "$url/status" -Method Patch -ContentType $json -Body '{"status":"READY","resolution":"Заменён разъём питания"}'
Invoke-RestMethod -NoProxy -Uri "$url/status" -Method Patch -ContentType $json -Body '{"status":"ISSUED"}'
Invoke-RestMethod -NoProxy -Uri $url
Invoke-RestMethod -NoProxy -Uri "$base/reports/workload" | ConvertTo-Json
Invoke-RestMethod -NoProxy -Uri "$base/reports/workload/export" -Method Post
Get-Content ./reports/workload.csv -Encoding UTF8
```

При создании сервер отвечает `201 Created` и указывает адрес чтения в заголовке `Location`, например `/tickets/4`. Если убрать поле `priority`, будет выбран `NORMAL`. При успешной смене статуса возвращается `200` и обновлённая заявка.

Повторное назначение специально вызывает **409 INVALID_TRANSITION**. После выдачи в ответе на GET по-прежнему видны мастер 1, результат ремонта и исходный срок. После одного полного прохода на свежем сервере в каждом из четырёх статусов будет одна заявка.

### Очередь и ошибки

`GET /tickets` показывает все заявки. Можно передать один фильтр или сразу два, например `?status=RECEIVED&priority=URGENT`. Сначала идут срочные заявки, внутри приоритета — более ранние, при равном времени — меньший ID.

Ошибки возвращаются как `application/problem+json`. Для автоматической обработки используйте поле `code`.

| HTTP | code | Когда возникает |
|---|---|---|
| 400 | INVALID_REQUEST | Сломанный JSON, неизвестный статус или приоритет, отсутствует обязательное значение, текст пустой или из пробелов |
| 404 | TICKET_NOT_FOUND | Нет заявки с таким ID |
| 404 | TECHNICIAN_NOT_FOUND | Назначают мастера с неизвестным ID |
| 409 | INVALID_TRANSITION | Пропуск, повтор, обратный переход или проигранная гонка назначений |
| 500 | REPORT_EXPORT_FAILED | Не удалось опубликовать отчёт |

## 4. Как показать изменение срока без пересборки

Значения в [application.yml](src/main/resources/application.yml) — 48 часов для обычной заявки и 8 для срочной. Остановите сервер и запустите тот же JAR с параметром:

```powershell
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=4h
```

Во втором окне создайте две новые заявки и сравните время приёма и срок в часах:

```powershell
foreach ($priority in 'URGENT', 'NORMAL') {
    $body = @{deviceName='TV'; issueDescription='No image'; priority=$priority} | ConvertTo-Json
    $t = Invoke-RestMethod -NoProxy -Uri 'http://127.0.0.1:8080/tickets' -Method Post -ContentType 'application/json' -Body $body
    $hours = ([DateTimeOffset]$t.dueAt - [DateTimeOffset]$t.receivedAt).TotalHours
    "$priority = $hours h"
}
```

Ожидаются `URGENT = 4 h` и `NORMAL = 48 h`. Затем остановите сервер и проверьте ошибку конфигурации:

```powershell
java -jar target/repairdesk-1.0.0.jar --repair.sla.urgent=48h
```

Приложение завершится с ошибкой `repair.sla.urgent must be shorter than repair.sla.normal`. Обе длительности обязательны и должны быть положительными.

## 5. Модуль «Файлы»

Модуль включён при обычном запуске. `GET /reports/workload` читает отчёт в JSON. `POST /reports/workload/export` записывает актуальную сводку в `./reports/workload.csv` на сервере и возвращает `204 No Content`. Путь отсчитывается от рабочего каталога процесса. Каталог создаётся автоматически. Его можно изменить через `repair.reports.directory` в YAML или аргумент `--repair.reports.directory=./exports`.

Формат — UTF-8 без BOM, разделитель запятая, конец строки CRLF. Первая колонка содержит название показателя, вторая — целое количество. Пример сразу после запуска:

```csv
metric,count
RECEIVED,1
IN_PROGRESS,1
READY,1
ISSUED,0
overdueCount,0
```

Просрочка — дополнительный показатель. Просроченные заявки уже учтены в своих статусах. Временный файл создаётся рядом с итоговым, затем заменяет его одним атомарным перемещением. Если файловая система не поддерживает операцию, приложение сообщает об ошибке. Тест `WorkloadCsvTest` воспроизводит такой отказ и проверяет содержимое предыдущего файла.

## 6. Зависимости и проверки

Версия Spring Boot зафиксирована в [pom.xml](pom.xml). Родительский POM согласует версии библиотек. Плагин Spring Boot упаковывает приложение с зависимостями в исполняемый JAR.

| Зависимость | Назначение |
|---|---|
| spring-boot-starter-webmvc | REST-контроллеры, JSON и встроенный Tomcat |
| spring-boot-starter-validation | Проверка входных DTO через `@Valid`, `@NotBlank` и `@NotNull` |
| spring-boot-starter-webmvc-test | JUnit Jupiter, MockMvc и поддержка тестового контекста Spring. Используется только в тестах |

| Класс теста | Что проверяет |
|---|---|
| TicketServiceTest | Без Spring проверяет сроки, границу просрочки, переходы, фильтры, сортировку и отчёт |
| ConcurrentAssignmentTest | Два потока стартуют вместе. Победитель один, его ID мастера сохранён |
| TicketHttpTest | Контракт HTTP, Location, смену статуса, коды ошибок |
| SlaIntegrationTest | Настоящий HTTP на случайном порту, запись и чтение с настройками 4 и 48 часов |
| InvalidSlaTest | Отказ запуска контекста при неверных или отсутствующих длительностях |
| WorkloadCsvTest | Публикацию, замену и сохранение файла при сбое |

Отдельный тест можно запустить командой `mvn "-Dtest=ConcurrentAssignmentTest" test`. Подробные результаты Maven сохраняет в `target/surefire-reports`.
