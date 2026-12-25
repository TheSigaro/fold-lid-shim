# Проверки FoldLidShim

## Как запустить всё

Нужны JDK 17 и Android SDK: platform android-36 и build-tools 36.0.0 согласно `app/build.gradle.kts` (compileSdk/targetSdk 36, minSdk 35, Java/Kotlin JVM 17).

```sh
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug
shellcheck build.sh
```

Отчёт JUnit: `app/build/reports/tests/testDebugUnitTest/index.html`, XML результатов: `app/build/test-results/testDebugUnitTest/`. Отчёт lint: `app/build/reports/lint-results-debug.html`, XML: `app/build/reports/lint-results-debug.xml`. APK Gradle: `app/build/outputs/apk/debug/app-debug.apk`.

Сборка через Docker включает модульные тесты и lint, затем assembleDebug. Скрипт вызывает `docker build --target apk --output out .`; результат цели `apk` - `out/app-debug.apk`.

```sh
./build.sh
adb shell dumpsys device_state | grep 'Override Request active'
adb install -r out/app-debug.apk
```

Устанавливать только на раскрытый телефон без активного запроса CLOSED: проверка выше должна показать `false`. Установка убивает процесс, но его запрос может остаться от мёртвого pid, и новый процесс не сможет его снять. Причина и восстановление описаны в [Проверках и сборке](docs/behavior.md#проверки-и-сборка) и [Остановке и логах](docs/behavior.md#остановка-и-логи).

## Модульные тесты

Исходники: `app/src/test/java/dev/pavlov/foldlidshim/`. Ниже перечислены 182 метода с `@Test` из 14 классов, каждый ровно одной строкой таблицы. Это проверки логики на JVM; они не подтверждают работу прошивки, экранов и доставки датчиков во сне.

Пометка «Деталь вне README» означает, что раздел README даёт контекст, но конкретное утверждение теста там не сформулировано. Для DirectPolicy важно ограничение уровня: это простая политика CLOSED/CANCEL, а путь OPENED проверяет OverridePlanner.

### ConfirmButtonPickerTest (14)

Фикстура `tree` моделирует дерево диалога Samsung: заголовок, пояснение, «Отмена» и основная кнопка с индексом 6; параметры меняют язык и ID кнопки. Фикстура `unfoldPrompt` повторяет дерево приглашения «Разложите телефон», снятое с SM-F966B 25.12.2026: заголовок, пояснение и единственная кнопка «Отмена» с индексом 5; параметр меняет подпись кнопки.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `realSamsungTree` | Русское дерево Samsung даёт основную кнопку с индексом 6. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `englishTitleIdentifiedByViewId` | Английское дерево с ID заголовка даёт кнопку 6. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `fallbackWithoutButton1` | При отсутствии button1 выбирается последняя непустая кнопка, индекс 6. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `legacyTitleWithoutViewId` | Русский заголовок без viewId распознаётся и даёт кнопку 6. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `legacyEnglishWithoutIds` | Английский заголовок Switch screens? без ID заголовка и основной кнопки даёт кнопку 6. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `foreignAlertWithButton1` | Чужой заголовок Delete file? без rear-display ID не позволяет выбрать даже button1. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `onlyCancelAndEmptyButtons` | Для обоих языков только отмена или отмена с пустой кнопкой не дают подтверждения. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `unfoldPromptHasNothingToConfirmAndIsDeclinedByItsOnlyButton` | Приглашение «Разложите телефон» с подписью отмены на русском, английском и украинском: подтверждать нечего, для отказа выбирается кнопка с индексом 5. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `dialogWithAConfirmButtonIsNeverDeclined` | Обычный диалог с кнопкой подтверждения (русский, английский, без ID button1) приглашением не считается. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `singleCancelWithoutTheRearDisplayTitleIsLeftAlone` | Единственная «Отмена» без ID заголовка rear display приглашением не считается. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `singleButtonThatIsNotTheNegativeOneIsConfirmedNotDeclined` | Единственная кнопка с ID button1 остаётся подтверждением с индексом 5, отказа нет. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `confirmButtonWithoutTextIsNotTheUnfoldPrompt` | Кнопка button1 с пустым текстом: дерево приглашением не считается, подтверждением остаётся кнопка с индексом 6. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `negativeButtonIsNeverPickedAsConfirmationInAnyLanguage` | Приглашение с подписью отмены на украинском и кликабельным пояснением: button2 подтверждением не выбирается. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `legacyWrapperClickableText` | Старый rear-display wrapper позволяет выбрать кликабельный TextView с индексом 1. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |

### DirectPolicyTest (9)

Общих фикстур нет; `decide` получает желание закрытия, текущее состояние и признак своего CLOSED, `applied` получает результат StateActivity, направление действия, наличие своего запроса и признак recovery, `abandonCancel` получает желание закрытия, состояние своего запроса, признаки остановки службы и recovery. Деталь вне README: эта простая политика допускает CLOSED при 4/5, тогда как README описывает правило службы не оспаривать чужие 4/5; тест не проверяет весь путь службы.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `closedAlreadyCurrent` | При желании закрытия и текущем 0 без своего запроса команда NONE. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `closedOwnRequestIsNotRepeated` | При своём CLOSED желание закрытия даёт NONE для неизвестного состояния и состояний 0-5. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `closingRequestsClosedUnlessAlreadyClosed` | При желании закрытия без своего запроса неизвестное состояние или 1-5 дают CLOSED. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `openingCancelsOwnClosedEvenIfCurrentIsOpenOrUnknown` | При желании раскрытия свой CLOSED снимается командой CANCEL при любом состоянии, включая неизвестное. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `openingAlreadyOpen` | Раскрытие без своего запроса при 2/3 даёт NONE. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `openingNeverContestsForeignOverrides` | Раскрытие без своего запроса при неизвестном состоянии, 0/1/4/5 даёт NONE на уровне DirectPolicy, без запроса OPENED. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `appliedMatchesFullTruthTable` | Все 16 сочетаний результата, направления, наличия своего запроса и recovery: действие применено при успехе, при своём запросе после CLOSED и при отсутствии запроса после снятия вне recovery. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |
| `appliedRecognizesCompletedActionsAfterTimeout` | Без успешного результата: снятие без оставшегося запроса и CLOSED со своим запросом применены; снятие при recovery и CLOSED без запроса нет. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |
| `pendingCancelIsAbandonedOnlyWhenClosedDecisionNeedsNoCancellation` | От ожидающего снятия служба отказывается при желании закрытия со своим CLOSED или без запроса; при своём OPENED, при желании раскрытия, при остановке службы и при recovery отказа нет. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |

### DirectMotionTest (11)

`sample` переводит миллисекунды в наносекунды, использует close=10°, open=15°, early=45° и по умолчанию включает ранний запрос.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `fastClosingRequestsAt45AndKeepsClosedWhileDescending` | Быстрое снижение 180 -> 90 -> 45° закрывает на 45°, удерживает на 30/0° и открывает на 15°. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `slowClosingWaitsForCloseThreshold` | Медленные отсчёты с секундным интервалом не закрывают до достижения 10°. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `flexStopDoesNotClose` | Остановка и колебания около 90° после 180/120° не закрывают телефон. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `jitterUsesHysteresis` | После 10° колебания 9-14° сохраняют закрытие, а 15° снимает его. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `closingAfterPauseNeedsFreshVelocity` | После паузы 1800 мс угол 45° не закрывает, но свежая скорость до 30° разрешает закрытие. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `failedClosedWaitsForDirectionChange` | После failed закрытие остаётся отмечено ошибочным на 8°, раскрытие 20° сбрасывает ошибку и разрешает новое закрытие. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `earlyThresholdJitterDoesNotRepeatedlyClose` | После раннего закрытия на 45° рост до 45.2° открывает, а колебания 44.8-45.1° не создают новых закрытий. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `disabledEarlyAndStaleTimestamp` | При выключенном раннем запросе 40° не закрывает, старый timestamp с 0° игнорируется, свежие 10° закрывают. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `retryStopsOnConfirmationAndBelowOpen` | Повтор cancel разрешён сразу и через 1000 мс, прекращается после потери владения или выхода из зоны раскрытия. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `secondStickyRestartWithinTenMinutesTrips` | Второй sticky-перезапуск через 600000 мс включает предохранитель, через 600001 мс или при времени из будущего не включает. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `activeClosedNeverLaunchesSecondActivity` | Свой активный CLOSED даёт NONE при неизвестном состоянии и 0/2/3, исключая вторую команду закрытия. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |

### HallDiagnosisTest (5)

В каждом тесте создаётся отдельная история диагноза; observe задаёт состояние без собственного запроса, onAngle - реальный угол.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `noEvidenceIsUnknown` | Без углов, в том числе после состояния 0 и NaN, диагноз остаётся UNKNOWN. | [Диагноз Холла и что делает костыль](docs/behavior.md#диагноз-холла-и-что-делает-костыль) |
| `closedNeedsZeroAngleAndFullMinute` | При старте в 1000 мс и постоянном 0° диагноз STUCK_CLOSED появляется ровно в 61000 мс, а 20° возвращает UNKNOWN и обновляет максимум. | [Диагноз Холла и что делает костыль](docs/behavior.md#диагноз-холла-и-что-делает-костыль) |
| `stuckOpenNeedsAngleMovement` | Неизменное состояние 2/3 требует движения угла для STUCK_OPEN, а последующий согласованный 0 даёт WORKING. | [Диагноз Холла и что делает костыль](docs/behavior.md#диагноз-холла-и-что-делает-костыль) |
| `recoveryAndDisagreement` | После STUCK_CLOSED согласованное раскрытие даёт WORKING, рассогласование возвращает UNKNOWN, а согласованный 0 снова даёт WORKING. | [Диагноз Холла и что делает костыль](docs/behavior.md#диагноз-холла-и-что-делает-костыль) |
| `concurrentAndTentDoNotProveOpen` | Состояния 1/4/5 даже при движении 0 -> 180° не доказывают открытый Холл и дают UNKNOWN. | [Диагноз Холла и что делает костыль](docs/behavior.md#диагноз-холла-и-что-делает-костыль) |

### HingeAngleMathTest (5)

`noInvert` отключает инверсию трёх осей; используются синтетические векторы, допуск угла 0.001°. Все строки описывают детали вне README: в нём упомянуты источник accel и инверсия, но не формула и обработка некорректных векторов.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `oppositeVectorsAreClosed` | Противоположные векторы (0,0,9.8) и (0,0,-9.8) дают закрытый угол 0°. | [Главный экран](docs/behavior.md#главный-экран) |
| `perpendicularVectorsAreHalfOpen` | Перпендикулярные векторы разной длины дают 90°. | [Главный экран](docs/behavior.md#главный-экран) |
| `alignedVectorsAreFlatRegardlessOfMagnitude` | Сонаправленные векторы с отношением длин 1:2 дают 180°. | [Главный экран](docs/behavior.md#главный-экран) |
| `axisInversionCorrectsSubWithoutMutatingInputs` | Инверсия x/z исправляет sub до 180° без изменения входа, а инверсия каждой отдельной совпадающей оси даёт 0°. | [Главный экран](docs/behavior.md#главный-экран) |
| `zeroAndInvalidVectorsReturnNaN` | Нулевой вектор с любой стороны, NaN и бесконечность дают NaN. | [Главный экран](docs/behavior.md#главный-экран) |

### HingeBounceTest (15)

`sample` передаёт одинаковые признаки закрытия для угла 0°, время в миллисекундах и необязательное магнитное раскрытие.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `returnAfter198msIgnoresBounce` | После запроса и открытия на 119 мс возврат к 0° на 317 мс игнорирует дребезг длительностью 198 мс и очищает дедлайн. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `singleOpeningSampleExpiresWithoutMoreSamplesOrRearming` | Единственный кандидат раскрытия на 119 мс удерживается до 419 мс, затем отпускается без повторного взведения. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `magneticOpeningBypassesHold` | Магнитное раскрытие на 110 мс снимает удержание hinge и очищает дедлайн. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `outsideWindowAndWithoutRequestNoHold` | Без запроса или ровно через 1500 мс после него раскрытие не удерживается. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `openingStartedInsideWindowKeepsFull300ms` | Кандидат на 1499 мс получает полные 300 мс удержания до 1799 мс. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `bounceWindowHoldReportsItsLengthOnce` | Удержание в окне 1,5 с сообщает длину 300 мс один раз, на вызове, где оно началось. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `closedHingeJumpingStraightToFullyOpenIsHeldWithoutRequestWindow` | Без запроса: после 0° отсчёт 180° на 5000 мс удерживается до 5900 мс, возврат к 0° на 5200 мс игнорируется как дребезг длительностью 200 мс. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `jumpReturningAfter800msIsIgnoredAndRearmsForTheNextGlitch` | Скачок, вернувшийся к 0° через 800 мс, игнорируется; следующий скачок через 200 мс снова удерживается на 900 мс. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `jumpLasting900msIsAcceptedWithoutRearming` | Скачок на 100 мс удерживается до 999 мс и на 1000 мс принимается как раскрытие, повторного удержания нет. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `middleZoneSampleAfterJumpAcceptsOpeningAtOnce` | Отсчёт 90° на 500 мс во время удержания скачка сразу принимает раскрытие и очищает дедлайн. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `openingThroughMiddleZoneIsNeverTreatedAsJump` | Раскрытие 0° -> 90° -> 180° вне окна запроса не удерживается ни на одном отсчёте. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `magneticOpeningDisarmsJumpHold` | После магнитного раскрытия и после `release()` отсчёт 180° не удерживается. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `newClosedRequestDoesNotShortenJumpHold` | Новый запрос CLOSED на 150 мс не сдвигает дедлайн удержания скачка 1000 мс. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `jumpInsideBounceWindowGetsLongHold` | Скачок на 300 мс внутри окна 1,5 с получает удержание 900 мс, дедлайн 1200 мс. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `firstFullyOpenSampleWithoutClosedHistoryIsNotHeld` | Первый отсчёт 180° без предшествующего закрытого положения не удерживается. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |

### SensorRecordingLogicTest (3)

Используются списки RecordingSensor, временная смена Locale на Germany с восстановлением и отдельные бюджеты времени/байтов.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `selectsEligibleTypesAndPrefersFirstNonWakeUp` | Из списка выбираются только доступные continuous/on-change типы, первый non-wakeup предпочтён wakeup, защищённые и одноразовые исключаются. | [Запись датчиков](docs/sensor-recording.md#запись-датчиков) |
| `formatsEveryValueWithoutLocaleAndEscapesCsvFields` | При немецкой локали сохраняются все шесть чисел с точкой, CSV-кавычки экранируются, а header содержит время и модель. | [Запись датчиков](docs/sensor-recording.md#запись-датчиков) |
| `timeLimitIncludesBoundaryAndSizeCountsUtf8BeforeWriting` | Бюджет истекает точно на границе 90 секунд, учитывает UTF-8 до записи и не увеличивает счётчик при отказе по размеру (деталь вне README: порядок учёта байтов и отказа). | [Запись датчиков](docs/sensor-recording.md#запись-датчиков) |

### SleepPolicyTest (7)

Каждый тест использует новый SleepPolicy; времена заданы в миллисекундах, desired сообщает желание, интерактивность и владение.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `sleepCancellationBlocksAndSpuriousWakeLocks` | Отмена во сне блокирует CLOSED, пробуждение до 1500 мс после отмены требует LOCK, а ровно через 1500 мс разрешает REQUEST_CLOSED. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `screenOffGraceIncludesOneSecond` | Отмена при интерактивном экране считается связанной со сном включительно до 1000 мс после screenOff. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `normalCancellationDoesNotBlock` | Обычная отмена при интерактивном экране не блокирует CLOSED. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `sleepingCloseIsAllowedAndOpeningWakesOnlyOnTransition` | Начальное открытие не будит, закрытие во сне разрешено, а следующий переход в открытие будит только один раз. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `ownedRequestUsesCancelAndOpeningClearsSleepHistory` | Раскрытие со своим запросом не требует отдельного WAKE, очищает историю отмены во сне и не создаёт команд при последующем screenOn. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `ordinaryWakeAfterSleepingCloseRequestsClosed` | После закрытия во сне обычное пробуждение без своего запроса разрешает REQUEST_CLOSED. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `preservedRequestSleepsAndWakesWithoutReplacementOrLock` | Сохранённый свой CLOSED переживает screenOff и screenOn без нового запроса, блокировки и записи sleepCancelAt. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |

### ThresholdValidationTest (3)

Общих фикстур нет; все строки - детали вне README: раздел настроек упоминает пороги, но не эти правила валидации.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `acceptsEndpointsAndStrictlyOrderedThresholds` | Конечные пороги в диапазоне 0-180° принимаются при строгом close < open, включая крайние значения. | [Главный экран](docs/behavior.md#главный-экран) |
| `rejectsOutsideEqualAndReversedThresholds` | Пороги вне 0-180°, равные и переставленные пороги отклоняются. | [Главный экран](docs/behavior.md#главный-экран) |
| `rejectsNonFiniteValues` | NaN и обе бесконечности отклоняются в любом из двух порогов. | [Главный экран](docs/behavior.md#главный-экран) |

### MagnetFoldDetectorTest (21)

`Capture` собирает времена closing/opening; `feed` создаёт поле H + M*amount, `vector` добавляет поперечную составляющую. Время помощников в миллисекундах переводится в наносекунды; параметры по умолчанию берутся из MagnetParams. Таблица сначала описывает окно и калибровку, затем предварительные решения и защиту от ложных событий.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `stationaryJumpAndOpeningHaveRearmAndHold` | Скачок поля в Flex выдаёт одно closing на 200 мс, а после hinge 0 opening запрещён до выдержки и появляется на 1110 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `reboundAfterOpeningCannotCloseBeforeHinge180` | После opening отскок поля не выдаёт closing до нового hinge 180 и перехода в 90°, после которых closing разрешён. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `pureRotationIsCompensated` | При чистом вращении с гироскопом 4 рад/с модуль score не превышает 5 и событий нет. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `gapAndOutOfOrderSamplesCannotMakeAJump` | Разрыв более 200 мс, нарушение порядка и отсчёт старше секунды не создают скачка, после разрыва score равен 0. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `openHingeAndExpiredFlexBlockClosing` | Открытый hinge 180° и Flex 90° старше 10 с блокируют closing. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `calibrationFitsSphereAndRejectsPoorCoverage` | Сфера радиуса 42 с центром H восстанавливается с ошибкой меньше 1e-6, плохое покрытие и утроенный радиус отвергаются. | [Калибровка H](docs/magnetometer.md#калибровка-h) |
| `scheduledCalibrationAcceptsCoveredSphereEvenAfterMovementStops` | После покрытия сферы и остановки движения плановая калибровка принимает ровно один H и радиус 42 без событий складывания. | [Калибровка H](docs/magnetometer.md#калибровка-h) |
| `preliminarySamplesUseConfiguredMotionPolicyWithoutChangingHingeHistory` | Предварительный угол использует пользовательский open=15/120°, но не меняет реальное closed и историю скорости hinge. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `preliminaryPolicyDeduplicatesOwnedRequestAndWatchdogRestoresHinge` | Предварительное closing даёт CLOSED без владения и NONE при владении, watchdog возвращает CANCEL по реальному hinge, а hinge 180 немедленно отвергает closing. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `watchdogConfirmsOrRollsBackAndBlocksForThirtySeconds` | Closing истекает ровно через 1500 мс с блокировкой 30 с, подтверждение hinge отменяет таймаут, а неподтверждённое opening увеличивает falseCount. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `directionFilterRejectsBothSignsAndKeepsAlignedLidMotion` | Для обоих знаков скачка поперечное отношение 0.64 допускает событие, а 0.66 отвергает. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `foreignFieldQuarantinesItsRemovalAndRecoversAfterQuietInterval` | Поле 140 мкТл блокирует своё удаление и ранние opening, после тихого интервала opening появляется на 12200 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `rollbackRearmsBothDirectionsWithoutAnotherConfirmingHinge` | После inhibitUntil обе стороны могут снова выдать событие без нового подтверждающего hinge, но до конца запрета повторов нет. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `initialCachedHingeSeedsStateButLaterStaleHingeIsIgnored` | Первый кэшированный hinge 0 задаёт состояние даже после свежего gyro, следующий старый hinge 180 игнорируется и opening остаётся возможным. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `openingWatchdogUsesEightHundredMillisecondsClosingKeepsFifteenHundred` | Opening истекает ровно через 800 мс, closing через 1500 мс, обе стороны запрещаются на следующие 30 с. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `phantomClosingBlocksFastRemovalButAllowsOpeningAfterOneSecond` | Фантомный рост поля при закрытом hinge блокирует падение через 100 мс даже с поперечной составляющей, но допускает opening при падении через 1000 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `closingSettlingBeforeOpeningHoldIsNotPhantom` | Рост до истечения 700 мс после hinge 0 не считается фантомом и допускает opening на 800 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `openingRejectsOnlyRiseBeforeWindow` | Рост перед окном на 15 мкТл запрещает opening, нулевой рост и падение на 15 мкТл допускают его на 1650 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `phantomDuringQuarantineExtendsItEvenWhenPreviewIsBlocked` | Новый фантом внутри карантина продлевает запрет даже при заблокированном preview, и opening появляется только на 3800 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `quietPhoneNeedsLargerOpeningButMissingOrMovingGyroUsesNormalThreshold` | При gyro 0.1 падение 25 мкТл не открывает, 40 открывает, а gyro 1.0 или отсутствие gyro допускают падение 25. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `openingRequiresFullPreWindowHistoryAfterStartAndGap` | После старта и после разрыва без полной предыстории pre-window скачок поля не выдаёт opening. | [Магнитометр](docs/magnetometer.md#магнитометр) |

### MagnetFoldDetectorReplayTest (4)

Ресурсы `app/src/test/resources/sensors-{1,2,3,4}-trim.csv` читаются в порядке строк: type 4 -> onGyro, type 14 -> onMag, type 36 -> onHinge. Event хранит направление, timestamp и score. Переходы hinge служат эталоном, одноимённое событие сопоставляется в пределах 1.5 с; базовые опережения заданы в самих тестах. Это реплей реальных записей, без маскировки ложных событий сторожем preview.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `realRecordingLeadsHingeWithoutFalseEvents` | Запись 1 даёт ровно 7 сигналов для 8 целевых переходов, без ложных событий, с остатком вращения <22, заданными опережениями и итоговой сферой rms=2.89/R=42.26 при отсутствии плановых принятых калибровок. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `closedRecordingHasNoEventsEvenAfterForeignFieldAndPartialOpenings` | Запись 2 с внешним полем и частичными раскрытиями не даёт событий при одинаковых close/open порогах 18, 20 и 22. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `laptopMovementDoesNotOpenClosedPhone` | Запись 3 при порогах 18/20/22 даёт только closing около 6.16 с и opening около 86.52 с, без событий у ноутбука на 20-35 с и без ухудшения базового опережения более чем на 30 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `scenarioRecordingPreservesV13CoverageWithoutLaptopEvents` | Запись 4 содержит 18 переходов и сохраняет минимум 14/13/13/14 событий для 18/18, 20/20, 22/22, 20/18, без ложных событий и событий на 59-79 с, с ухудшением заданных опережений не более 30 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |

### MagnetPreviewTest (3)

Общих фикстур нет: каждый тест для обоих направлений создаёт MagnetPreview, начинает предварительное событие на отметке 5 с и подаёт отсчёты hinge и проверку срока с отметками в наносекундах.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `delayedHingeDeliveryConfirmsUsingSensorTimestampBeforeExpire` | Отсчёт hinge с отметкой датчика через 250 мс после события, обработанный уже после окна 800/1500 мс, подтверждает событие с опережением 250 мс; следующая проверка срока ничего не отменяет, ложных событий и запрета нет. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |
| `missingHingeExpiresAtWindowAndBlocksPreviewFor30Seconds` | Без hinge проверка срока за 1 нс до окна ничего не меняет, после окна возвращает событие, считает его ложным один раз и запрещает новые события на 30 с от момента проверки; за 1 нс до конца запрета событие не начинается, на его границе начинается. | [Магнитометр](docs/magnetometer.md#магнитометр) |
| `hingeRequiresMatchingAngleAndTimestampAtOrAfterPreview` | Отсчёт на 1 нс раньше события или с углом 45° не подтверждает; отсчёт с отметкой события и углом 0° для closing или 90° для opening подтверждает с опережением 0 мс. | [Магнитометр](docs/magnetometer.md#магнитометр) |

### OverridePlannerTest (76)

Общих фикстур нет: каждый сценарий создаёт OverridePlanner, plan получает желание, системное состояние, своё состояние или null, интерактивность и время в миллисекундах. Именованные параметры уточняют свежесть свидетельства, зоны hinge, подтверждение открытия и доступность запроса. Для удобства строки сгруппированы ниже по смыслу.

#### Живой Холл и свежесть решения

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `workingHallNeedsNoRequestAndLogsOncePerClosure` | При системном 0 без владения закрытие даёт NONE и один лог на эпизод, следующий эпизод снова логируется. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `recoveredHallKeepsEitherOwnedRequestUntilOppositeDirection` | Восстановившийся Холл не снимает свой CLOSED/OPENED до противоположного направления, которое даёт CANCEL. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `systemOpeningInvalidatesStickyClosedForEveryOpenStateAndScreenMode` | Выход системы из 0 в любое 1/2/3 при любом режиме экрана сбрасывает закрытое решение, игнорирует свидетельства не позже перехода и разрешает CLOSED только по более свежему. Для 2 и 3 назначен срок проверки ложного раскрытия 2100 мс, для 1 его нет. По более свежему свидетельству REQUEST_CLOSED уходит сразу: закрытие началось при системном 0, скорость датчика неизвестна, доверия нет. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `systemOpeningWithOwnedRequestDoesNotInvalidateDecision` | При своём запросе выход системы из 0 не записывает сброс решения, после потери владения CLOSED остаётся разрешён (деталь вне README о сохранении решения при своём запросе). | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `firmwareOpeningNeverWakesEvenWhenConfirmationArrivesLater` | Системное раскрытие из 0 не даёт WAKE даже при более позднем магнитном подтверждении, независимо от желания на момент перехода. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `earlySystemObservationSignalsPendingClosedCancellationOnce` | Ранний observeSystem сообщает о необходимости снять ожидающий CLOSED один раз на выход из 0, следующий plan логирует сброс один раз, а новый цикл снова разрешает сигнал. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |

#### Уступка исправному датчику и ложное раскрытие

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `foldWaitsForALidSensorThatOpenedTheDeviceOnItsOwn` | Датчик в прошлое закрытие забрал состояние через 500 мс и сам раскрыл телефон: складывание при включённом экране даёт NONE с записью `closed while awake: waiting for the lid sensor` и срок 1500 мс; системный 0 через 600 мс снимает срок, запроса нет. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `trustedLidSensorThatDoesNotCloseGetsTheRequestAfterTheGraceAndNoSecondWait` | Если система за 1500 мс не перешла в 0, на сроке уходит REQUEST_CLOSED с записью `lid sensor did not close: request CLOSED`; следующее складывание запрашивается сразу и без записи. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `openingThatTheHingeNeverConfirmsIsUndoneAfterTwoSeconds` | Для 2 и 3: система ушла из 0 сразу в это состояние, решение «закрыто» и старое свидетельство остались. Сброс решения записан, срок 2000 мс от перехода, за 1 мс до него NONE, на нём REQUEST_CLOSED с записью о ложном раскрытии; отметка раскрытия снята, следующее складывание запрашивается сразу. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `openingThroughTentOrEndingInTentIsLeftAlone` | Раскрытие через состояние 1 не получает срока проверки и не даёт запроса даже через минуту с прежним свидетельством; прямой переход в 2, сменившийся состоянием 1, срока и запроса тоже не даёт. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `hingeConfirmationInTimeLeavesTheOpeningAlone` | Прямой переход в 3 назначает срок, hinge раскрывает решение через 400 мс: срок снят, запросов нет, а следующее складывание ждёт датчик. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `falseOpeningOfASleepingPhoneIsClosedWithRelock` | Ложное раскрытие при погашенном экране: на сроке 2000 мс REQUEST_CLOSED_AND_RELOCK с той же записью, без дополнительной выдержки сна. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `trustedGraceIsNotExtendedWhenThePhoneFallsAsleep` | Срок ожидания датчика 6500 мс сохраняется, когда экран погас на 5400 мс; на сроке REQUEST_CLOSED_AND_RELOCK с записью `closed while asleep: request CLOSED`. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `trustedGraceIsNeitherExtendedNorCutShortWhenTheUserWakesThePhone` | Выдержка сна при доверии не обрывается пробуждением на 5200 мс и не продлевается: на сроке 6000 мс REQUEST_CLOSED с записью `lid sensor did not close: request CLOSED`. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `ownClosedDropsTrustOnlyAfterTwoSeconds` | Свой CLOSED, проживший 2000 мс, снимает доверие, и следующее складывание запрашивается сразу; проживший 1999 мс не снимает, и складывание ждёт датчик. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `sensorThatReplacedAShortOwnRequestAndThenOpenedIsTrusted` | Датчик забрал состояние у своего запроса через 500 мс после решения и потом сам раскрыл телефон: следующее складывание ждёт датчик. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `endOfAnUnrecognisedForeignClosedIsUndoneAsAFalseOpening` | Чужой CLOSED, сменивший короткий свой запрос, не распознан; после его снятия системой переход 0 -> 3 получает срок 2000 мс, на нём REQUEST_CLOSED с записью о ложном раскрытии. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `trustedSensorIsNotWaitedForInAnotherAppsDisplayMode` | При доверии и чужом состоянии 4 запрос уходит сразу, срока ожидания нет. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `takeoverOfForeignClosedKeepsItsOwnRuleWhenTheSensorIsTrusted` | При доверии состояние 5 не оспаривается, чужой 0 после него ждёт перехвата 1000 мс, на сроке TAKE_OVER_CLOSED. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `openingWhileTheOwnRequestSettlesGivesNoTrust` | Переход 0 -> 2 через 200 мс после окончания своего запроса раскрытием не считается и доверия не даёт: REQUEST_CLOSED сразу и без записи. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `falseOpeningClockRestartsAfterTheHingeConfirmedAnOpening` | После прямого перехода в 3 hinge подтвердил раскрытие; новое «закрыто» без свежего свидетельства запускает отсчёт заново: срок 62000 мс, до него NONE, на нём REQUEST_CLOSED. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `falseOpeningThatDipsIntoTentRestartsTheClock` | Прямой переход в 2, затем состояние 1 и снова 2: в состоянии 1 срока нет, от возврата отсчёт идёт заново, срок 152000 мс, на нём REQUEST_CLOSED. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `sensorThatClosesLaterThan1200MsIsNotWaitedFor` | Датчик забрал состояние через 1200 мс после решения: доверие есть, следующее складывание ждёт. Через 1201 мс: доверия нет, запрос сразу. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `closureThatStartsAlreadyClosedTellsNothingAboutTheSensor` | Закрытие, начавшееся при системном 0, замера не даёт: без прошлого замера доверия нет и складывание запрашивается сразу. Замер 1500 мс переживает дёрганье решения при системном 0, и медленный датчик доверия не получает. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `measurementTakenBeforeAFalseOpeningDoesNotBringTheTrustBack` | Замер 600 мс сбрасывается вместе с доверием при ложном раскрытии: позднее раскрытие через 400 мс после переходного 0 доверия не возвращает, складывание запрашивается сразу. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `sensorThatMissedTheGraceIsTrustedAgainOnlyAfterAFastClosure` | Доверенный датчик не уложился в выдержку и забрал состояние через 2000 мс: следующее складывание запрашивается сразу. После закрытия за 400 мс и раскрытия складывание снова ждёт датчик. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `lateStateAfterTheOwnCancelGivesNoTrustToAStuckSensor` | Залипший датчик: после CANCEL долгого своего запроса настоящее состояние 3 пришло через 400 мс после переходного 0. Это считается раскрытием, но доверия не даёт: следующее складывание запрашивается сразу. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `tentReportedByTheCallbackCountsWhenTheWorkerMissedIt` | Время состояния 1 из колбэка, более позднее, чем предыдущая оценка, делает вход в 2 входом через состояние 1: срока и запроса нет. Более раннее не учитывается: срок 12000 мс. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `falseOpeningVerdictWaitsForABusyActivityGate` | На сроке ложного раскрытия при занятом запуске REQUEST_CLOSED возвращается, но отметка раскрытия сохраняется; следующая оценка даёт REQUEST_CLOSED с записью и снимает отметку. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |

#### Закрытие и выдержка во сне

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `stuckOpenRequestsClosedImmediately` | При включённом экране и системном 2 закрытие немедленно даёт REQUEST_CLOSED, а наличие своего 0 подавляет повтор. | [Как работает переключение](docs/behavior.md#как-работает-переключение) |
| `sleepingFoldWaitsBeforeRequestingClosedWithRelockEvenWithoutScreenEvents` | Закрытие во сне запускает дедлайн 1010 мс от отсчёта 10 мс, до него даёт NONE, на нём REQUEST_CLOSED_AND_RELOCK даже без screen events. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `sleepingFoldFollowsHallBeforeDeadlineWithoutLaunchingActivity` | Если Холл сообщает 0 до дедлайна закрытия во сне, запрос не отправляется, дедлайн очищается и логируется следование системе. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `openingClearsSleepingClosedDeadlineAndNextClosureStartsNewGrace` | Раскрытие даже без подтверждения очищает дедлайн закрытия во сне, следующее закрытие получает новую полную выдержку. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `userWakingDuringGraceRequestsClosedImmediatelyWithoutRelock` | Пробуждение пользователем во время выдержки немедленно даёт REQUEST_CLOSED без повторной блокировки и очищает дедлайн. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `freshSleepingCloseAfterSystemOpeningGetsFullGrace` | Свежее закрытие во сне после системного раскрытия получает полные 1000 мс, после дедлайна возвращается REQUEST_CLOSED_AND_RELOCK до появления владения. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |

#### Залипание «закрыто» и recovery

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `stuckClosedWaitsExactly700AndRefusalWaitsForDirectionChange` | Открытие при системном 0 даёт REQUEST_OPENED ровно через 700 мс, отказ не повторяется до смены направления и новой выдержки. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `recoveryMustFinishBeforeOpenedAndKeepsFirstSampleTime` | Pending recovery задерживает OPENED, сохраняя время первого отсчёта, поэтому после завершения recovery запрос разрешён без новой выдержки. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `busyActivityDoesNotConsumeOpenedAttempt` | При requestsAllowed=false на дедлайне OPENED не отправляется и попытка сохраняется до разрешения запросов (деталь вне README). | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `graceRestartsWhenHingeLeavesOpenZoneOrSystemOpens` | Выход hinge из открытой зоны или выход системы из 0 сбрасывает выдержку, и новые 700 мс отсчитываются заново. | [Залипание «закрыто»](docs/behavior.md#залипание-закрыто) |
| `magnetOpeningCanCancelButCannotRequestOpenedBeforeRealHinge` | Магнитное открытие может снять свой CLOSED, но без реального hinge в openedZone не запускает OPENED и его дедлайн. | [Магнитометр](docs/magnetometer.md#магнитометр) |

#### Подтверждение раскрытия и пробуждение

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `confirmedOpeningOwnClosedCancelsEvenWhileAsleep` | Подтверждённое раскрытие со своим CLOSED даёт CANCEL даже во сне. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `unownedSleepingOpeningWakesOnlyOnceAndInitialOpenDoesNotWake` | Начальное открытие во сне не будит, переход закрыто -> подтверждённо открыто без владения даёт WAKE только один раз. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `sleepingOwnClosedWaitsForConfirmationAndFalseOpeningDoesNothing` | Во сне свой CLOSED сохраняется при неподтверждённых и ложных раскрытиях с однократным логом ожидания, подтверждение даёт CANCEL. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `sleepingUnownedOpeningKeepsWakeUntilConfirmation` | Без владения раскрытие во сне сохраняет ожидание до подтверждения, затем даёт WAKE с однократным логом. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `falseUnownedOpeningAndUserWakeConsumeNoWakeAction` | Ложное раскрытие не даёт WAKE, а самостоятельное пробуждение пользователя поглощает ожидающий WAKE и не оставляет его на следующий сон. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |
| `interactiveOpeningStillCancelsOnFirstUnconfirmedEvent` | При интерактивном экране первое неподтверждённое раскрытие со своим CLOSED сразу даёт CANCEL. | [Сон закрытого телефона](docs/behavior.md#сон-закрытого-телефона) |

#### Окно после окончания своего запроса

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `closingAfterOwnCancellationSurvivesBothSystemObservationOrders` | Для 1/2/3 и обоих режимов экрана: после CANCEL своего CLOSED и нового закрытия со свидетельством на 300 мс запрос исчезает, а состояние 1-3 приходит сразу или через промежуточный 0 за 5 мс до него. Раскрытием это не считается, сброса решения нет: при включённом экране сразу REQUEST_CLOSED, во сне выдержка 1000 мс и REQUEST_CLOSED_AND_RELOCK; оба порядка дают одинаковые решения. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `systemOpeningAfterOwnEndSettleStillInvalidatesOldClosedEvidence` | Выход системы из 0 в 1/2/3 через 251 мс после окончания своего запроса считается раскрытием один раз: сброс решения записан, свидетельства не позже перехода устарели, более свежее запускает выдержку для датчика (он забрал состояние через 100 мс) и через 1500 мс даёт REQUEST_CLOSED. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `ownEndSettleIncludes250MillisecondsWithoutExtendingOnRepeatedObservation` | Граница окна: переход ровно через 250 мс после окончания своего запроса раскрытием не считается и даёт REQUEST_CLOSED, через 251 мс считается и даёт сброс решения; повторные наблюдения 0 без запроса окно не продлевают. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `oldSystemOpeningDoesNotInvalidateFreshCloseAfterOwnCancellation` | Давнее системное раскрытие остаётся с прежней отметкой: после своего CLOSED, CANCEL и нового закрытия переход 0 -> 1/2/3 в окне отметку не сдвигает, свидетельство новее её даёт REQUEST_CLOSED без записи о сбросе. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |

#### Чужой запрос состояния

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `rearDualHeldByAnotherAppIsNeverFought` | Свой CLOSED сменён чужим состоянием 5: переход 0 -> 5 раскрытием не считается, запроса нет, строка `another app holds device state 5, no request` пишется один раз. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `rearDualIsNotFoughtOnFreshClosureOrWhileAsleep` | При новом складывании и во сне состояние 5 не оспаривается, выдержка сна не заводится. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `closedIsRequestedAgainWhenTheOtherAppReleasesRearDual` | Переход 5 -> 2 раскрытием не считается и при включённом экране сразу даёт REQUEST_CLOSED; при следующем чужом состоянии 5 строка журнала пишется снова. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `rearDualReleasedWhileAsleepGetsTheSleepingGrace` | Если состояние 5 отпущено во сне, заводится выдержка 1000 мс, затем REQUEST_CLOSED_AND_RELOCK. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `otherForeignStateGetsOneClosedRequestPerClosure` | Чужое состояние 4 получает один REQUEST_CLOSED за закрытие; после того как своё CLOSED снято тем же состоянием, запроса нет до следующего складывания. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `otherForeignStateReplacingOwnRequestIsAnsweredOnceAndBusyGateDoesNotCount` | Состояние 4, сменившее свой CLOSED, получает один ответный REQUEST_CLOSED; решение при занятой StateActivity попыткой не считается. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `closedLeftByAnotherAppAfterRearDualIsTakenOverAfterGrace` | CLOSED, появившийся после состояния 5, при включённом экране ждёт 1000 мс и даёт TAKE_OVER_CLOSED; после своего запроса дедлайн очищен. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `closedLeftByAnotherAppIsNotTakenOverWhileAsleep` | Во сне чужой CLOSED не перехватывается и дедлайна нет; выдержка 1000 мс начинается при пробуждении. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `endOfAnotherAppsClosedIsNotASystemOpening` | Переход чужого CLOSED в 3 раскрытием не считается: служба ждёт шарнир 1000 мс (`CLOSED ended on its own: waiting for the hinge`) и затем даёт REQUEST_CLOSED. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `ownRequestTakenAwayAfterLongHoldMarksLaterClosedAsForeign` | Свой CLOSED продержался минуту и был снят без смены состояния: оставшийся CLOSED перехватывается, а его конец не считается раскрытием. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `openingFromSleepThatSkipsTentIsLeftToTheHinge` | Свой CLOSED снят во сне, система ушла из 0 сразу в 2: служба ждёт шарнир до 1000 мс, пробуждение срок не меняет, после отсчёта шарнира запроса нет. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `closedThatEndedWhileAsleepIsRequestedWithRelockAfterTheSameGrace` | Чужой CLOSED кончился во сне, шарнир закрыт: через те же 1000 мс REQUEST_CLOSED_AND_RELOCK. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `hingeGraceIsNotPassedOnToATakeover` | Телефон приоткрыли и закрыли при признаке чужого CLOSED: срок ожидания шарнира перехвату не достаётся, перехват идёт через свои 1000 мс после возврата в 0. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `unfoldPromptEndsTheTakeoverOfClosedThatTheSensorHolds` | Свой CLOSED продержался минуту и снят, перехват отправлен, система ответила приглашением раскрыть: после `sensorHoldsClosed()` пишется `system already CLOSED, no request`, второго перехвата и дедлайна нет, выход системы из 0 считается раскрытием. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `requestDeclinedAfterALongWaitDoesNotMarkClosedAsForeignAgain` | Приглашение отклонено через 4 с после запроса: время жизни отклонённого запроса не возвращает признак чужого CLOSED, перехвата нет, выход системы из 0 считается раскрытием. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `unfoldPromptForAPlainRequestLeavesTheSensorMeasured` | Обычный запрос опоздал на мгновение, датчик уже закрыл телефон, приглашение отклонено: замер датчика 150 мс остаётся, при следующем складывании служба ждёт датчик. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `realOpeningThroughTentCountsBeforeTheUnfoldPromptWasEverShown` | Свой CLOSED снят через 32 с, телефон спит, приглашения не было: уход системы из 0 в состояние 1 считается раскрытием, запроса нет. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `openingRightAfterTheDeclinedRequestEndedIsCounted` | Раскрытие через 200 мс после конца отклонённого запроса считается раскрытием: окна 250 мс после такого запроса нет. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `openingSeenTogetherWithTheEndOfTheDeclinedRequestIsCounted` | Конец отклонённого запроса и состояние 1 увидены одной оценкой: раскрытие засчитано. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `decisionThatFlickeredUnderTheDeclinedRequestDoesNotMeasureTheSensor` | Решение ушло и вернулось под отклонённым запросом: замера скорости датчика нет, следующее складывание идёт с запросом. | [Когда датчик Холла работает](docs/behavior.md#когда-датчик-холла-работает) |
| `foreignClosedThatEndsThroughTentIsUndoneWhenTheHingeNeverConfirms` | Чужой CLOSED кончился через состояние 1, шарнир закрыт, система в 3: раскрытие засчитано, через 2000 мс REQUEST_CLOSED по правилу ложного раскрытия. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `openingThroughTentEndsTheSuspicionThatClosedIsAnotherApps` | После раскрытия через состояние 1 телефон снова закрыт, шарнир ничего не сообщил: вернувшийся CLOSED чужим не считается, перехвата и дедлайна нет. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `shortOwnRequestReplacedBySensorKeepsSystemOpeningMeaning` | Свой CLOSED снят через 300 мс после запроса, как при исправном Холле: перехвата нет, выход системы из 0 остаётся раскрытием. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `takeoverUndoneTwiceInARowIsNotRepeated` | Два перехвата подряд сняты чужим состоянием 5 через 500 мс: третьего перехвата и дедлайна нет. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `takeoverThatNeverGetsTheRequestStopsAfterTwoAttempts` | Если после решения о перехвате свой запрос так и не появился, решение повторяется один раз и больше не выдаётся. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |
| `takeoverThatLastedAllowsNewAttempts` | Перехват, продержавшийся минуту, обнуляет счёт попыток: следующие перехваты снова разрешены. | [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния) |

### ActionGateTest (6)

Общих фикстур нет: каждый тест создаёт ActionGate, регистрирует действие `a` со сроком 10 и подставляет текущее время функцией. ActionGate решает, исполнит ли StateActivity действие, от которого служба могла отказаться.

| Имя теста | Условия и ожидаемое решение | Правило README |
| --- | --- | --- |
| `abandonBeforeExecutionPreventsBlock` | Отказ до исполнения принимается один раз, повторный отклоняется; действие не выполняется, исход CANCELED. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |
| `abandonDuringAndAfterExecutionCannotRelockOrRepeat` | Отказ с блокировкой изнутри исполняемого действия и после него отклоняется; действие выполнено один раз, повтор даёт CANCELED. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |
| `relockIsConsumedOnceEvenAfterDeadline` | После отказа с блокировкой исход CANCELED_RELOCK выдаётся один раз, в том числе после срока; следующий вызов даёт CANCELED, действие не выполняется. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |
| `registerClearsOldRelockWithoutLosingNewAction` | Регистрация нового действия стирает пометку блокировки прежнего: прежнее даёт CANCELED, новое выполняется один раз. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |
| `foreignMissingAndExpiredIdsDoNotExecute` | Чужой и отсутствующий id и вызов ровно в срок действие не выполняют; отказ по чужому id и после просрочки отклоняется, просроченное действие повторно не исполняется. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |
| `abandonWaitsForRunningBlock` | Два потока: отказ во время исполнения ждёт его конца и отклоняется; действие завершается исходом EXECUTED, повтор даёт CANCELED. | [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) |

## Реплей записей датчиков

### Новая запись и общий формат

По разделу [Запись датчиков](docs/sensor-recording.md#запись-датчиков): нажмите «Запись датчиков», сверните приложение, несколько раз сложите и раскройте телефон; «Метка» добавляет якорь. «Стоп, осталось N с» завершает запись вручную, автоматическая остановка происходит через 90 с или при 30 МБ. Новый старт заменяет `files/sensors.csv`. После остановки UI показывает размер, число и типы зарегистрированных датчиков и ошибки регистрации. Запись работает отдельной foreground-службой с временным partial wake lock и не включает службу складывания. При остановке освобождаются слушатели, поток, wake lock и служба; после убийства процесса запись не возобновляется, буферизованные строки могут потеряться.

Для debug APK:

```sh
adb shell run-as dev.pavlov.foldlidshim cat files/sensors.csv > sensors.csv
python3 tools/sensors_report.py sensors.csv
```

Нужен Python 3.10+. Все четыре скрипта используют UTF-8 CSV с разделителем `;`, десятичной точкой и стандартным CSV-экранированием текстовых полей:

```text
elapsedNs;timestampNs;type;name;v0;v1;v2;...
elapsedNs;0;header;<unix-ms старта>;<Build.MODEL>
elapsedNs;0;state;<committed state>
elapsedNs;0;mark;<текст>
```

Первая колонка - время получения elapsedRealtimeNanos (в отчётах также называется receivedNs); вторая - SensorEvent.timestamp. Для state/mark время берётся из первой колонки, для измерений из второй. Сохраняются все значения, включая bias некалиброванных датчиков; модули используют первые три. Магнитное поле в мкТл, ускорение в м/с², гироскоп в рад/с, скаляры в единицах датчика. Ноль относительного времени отчётов соответствует header.elapsedNs.

Все скрипты принимают стандартный `-h` / `--help`. Аргументы ниже сверены с argparse. Примеры README для sensors_report и magnet_replay_report совпадают с кодом, но не перечисляют весь интерфейс: `--economy` там не описан, hall_capture_report и trim_sensor_recording там не документированы.

### magnet_replay_report.py

Назначение: повторить обработку type 14, гироскопа type 4 и hinge type 36 на записи, сравнить события с переходами hinge, исследовать фильтры, калибровку и длину карантина сильного поля. Нужны header и записи этих сенсоров в исходном порядке; type 65579 используется для диагностических меток движения.

Аргументы:

| Аргумент | Значение |
| --- | --- |
| `fixture` | Необязательный позиционный CSV; если нет `--hold-sweep`, печатает подробный отчёт для него, затем перебор выдержек. |
| `--hold-sweep CSV [CSV ...]` | Один или несколько CSV для перебора выдержек и порогов; при наличии имеет приоритет над fixture. |
| `--event-free-phase CSV START END` | Повторяемый параметр, три значения: файл и границы фазы без событий в секундах от header; используется при выборе выдержки. |
| `--sweep-json PATH` | Дополнительно записывает измерения перебора в JSON. |
| `--economy` | Флаг допущения, что экран интерактивен всю запись; записи не содержат экранных broadcasts. |

Без fixture и --hold-sweep argparse завершает запуск ошибкой. Примеры из [Магнитометра](docs/magnetometer.md#магнитометр) и [Длины карантина](docs/magnetometer.md#длина-карантина-перебор-после-сильного-поля):

```sh
python3 tools/magnet_replay_report.py app/src/test/resources/sensors-1-trim.csv
python3 tools/magnet_replay_report.py --hold-sweep app/src/test/resources/sensors-{1,2,3,4}-trim.csv --event-free-phase app/src/test/resources/sensors-4-trim.csv 59 79 --sweep-json /tmp/hold-sweep.json
```

Вывод содержит параметры, события и признаки кандидатов, причины блокировки, опережения hinge, ложные события, остаточный score вне переходов, попытки калибровки, таблицы перебора порогов и выдержек, выбранную выдержку и нарушения фаз без событий. Положительный leadMs означает опережение hinge. Пропуск перехода, ложное событие или событие в запрещённой фазе ограничивают пригодность параметров. Выбор выдержки справедлив только для переданных записей. Строгий фильтр сфер дан как диагностика; watchdog preview, rollback и его запрет не моделируются, датчики реплеятся непрерывно. Успешное завершение само по себе не означает отсутствие ложных событий: нужно читать отчёт.

### hall_capture_report.py

Назначение: сопоставить запись при живом Холле с журналом прошивки, оценить задержки доставки hinge и магнитных решений относительно callback состояния, рассмотреть угловые данные и перебор порогов.

Аргументы: два обязательных позиционных пути `csv_path log_path`, дополнительных опций кроме помощи нет.

```sh
python3 tools/hall_capture_report.py sensors.csv firmware.log
```

Входной CSV того же формата должен содержать header и state callbacks, сенсоры 2/14/36; импортированный магнитный реплей использует также type 4. Второй файл - текстовый лог с epoch-временем в начале строк и timestamped строками `lid_angle_fusion ts=... ns value [...]` или `hinge_angle ts=... ns value ...`. Скрипт также разбирает строки Input, политики `newState/lastState`, lid-switch update и wake. При отсутствии header/state или timestamped строк датчиков отчёт не строится.

Печатает Markdown-таблицы всех callback, соседних fusion/hinge, поля и score, задержек, углов, сопоставлений с политикой, перебора параметров и ответы о пределах наблюдения. Часы совмещаются по минимуму epoch минус timestamp сенсора; неизвестная минимальная задержка лога остаётся систематической погрешностью. Δ в мс - время сигнала минус время callback CSV: минус означает раньше, плюс позже. Измерение и доставка показаны отдельно. Начальный state не считается переходом. Сопоставление одноимённых переходов выполняется один к одному в пределах 1.5 с; пропуски не превращаются в нулевые задержки. Это проверка реального покрытия и задержек реплея, но не измерение точного физического порога Холла и не полная эмуляция службы.

### sensors_report.py

Назначение: первичный осмотр записи и временных окрестностей якорей, без запуска детектора складывания.

| Аргумент | Значение |
| --- | --- |
| `file` | Обязательный путь CSV описанного выше формата. |
| `--anchor-threshold FLOAT` | Порог всплеска ускорения в м/с², по умолчанию 6.0; конечное неотрицательное число. |
| `--window-ms INT` | Радиус окна вокруг якоря в мс, по умолчанию 1000; положительное целое. |
| `--step-ms INT` | Шаг таблицы в мс, по умолчанию 50; положительное целое. |

```sh
python3 tools/sensors_report.py sensors.csv --anchor-threshold 6 --window-ms 1000 --step-ms 50
```

Печатает число событий и средний период каждого сенсора, статистику модуля и осей магнитометра, якоря изменений hinge, состояний, меток и всплесков ускорения, затем таблицы окон. В каждой точке окна выбран последний отсчёт не позже неё, `n/a` означает отсутствие предшествующего измерения. По выводу проверяют наличие данных, частоты и последовательность событий перед реплеем; сам скрипт не выносит решения CLOSED и не доказывает корректность детектора.

### trim_sensor_recording.py

Назначение: подготовить компактную фикстуру из исходной записи, сохраняя порядок доставки строк.

Аргументы: обязательные позиционные пути `source target`, дополнительных опций кроме помощи нет.

```sh
python3 tools/trim_sensor_recording.py sensors.csv /tmp/sensors-trim.csv
```

Вход - общий CSV выше. Сохраняются type 14, 36, 65579, header, state, mark и каждый пятый отсчёт type 4, начиная с первого; строки короче четырёх полей и остальные типы отбрасываются. Результат записывается в target, скрипт ничего не печатает. Проверять нужно содержимое выходного файла и реплей по нему; подготовка фикстуры сама не проверяет решения.

Таким образом, magnet_replay_report и hall_capture_report проверяют детектор на реальных измерениях вместо выдуманных чисел, а sensors_report и trim_sensor_recording помогают проверить и подготовить эти измерения. Вместе с JVM-реплеями это воспроизводимая проверка записей, но не замена сценариям на телефоне.

## Ручные проверки на устройстве

Ниже приведены результаты проверок 02.11.2026 при работающем датчике Холла, сборка после коммита `053368f`. Это зафиксированные наблюдения, а не результат нового прогона при подготовке документа.

Лог приложения имеет формат `unixMs elapsedNs=N сообщение`:

```sh
adb shell run-as dev.pavlov.foldlidshim tail -40 files/timeline.log
```

Пробуждения и засыпания:

```sh
adb shell logcat -d -v monotonic | grep -E "PowerManagerService: (Waking up|Going to sleep)"
```

Причина `reason=application ... dev.pavlov.foldlidshim` означает, что экран разбудило приложение; такого быть не должно.

Состояние прошивки:

```sh
adb shell cmd device_state print-state
adb shell dumpsys device_state | grep -E "mCommittedState|mBaseState|mOverrideState"
```

### Флаг 2 переживает сон

Выключить службу, раскрыть телефон. Нажать «Закрыть принудительно», подтвердить диалог, нажать кнопку питания, подождать 50 с. Ожидается: dumpsys показывает mOverrideState CLOSED при mBaseState OPENED, строки `sleep cancel` нет. Кнопка питания будит внешний экран; тап по внешнему экрану также будит (`reason=tap`, `sec_touchscreen2`). «Открыть принудительно» снимает запрос, состояние 3. При выключенной службе диалог Samsung подтверждает пользователь: автоподтверждение работает только при включённом переключателе службы.

### Складывание при включённом экране

Ожидается последовательность:

```text
decision CLOSED
startActivity action=closed
requestState send state=0 generation=N flags=2
rear display dialog seen
rear display confirm click
device state=0
request callback onRequestActivated
```

Когда датчик Холла сам даёт 0:

```text
request canceled after activation, system state=0
request callback onRequestCanceled
device state=0
system already CLOSED, no request
```

Второго `decision CLOSED` и второй StateActivity быть не должно. Замер: внешний экран включается через 85-120 мс после решения; при медленном складывании решение опережает Холл на 0.6 с, при быстром Холл снимает запрос через 37-113 мс после активации.

### Раскрытие при включённом экране

Ожидается `device state=1` или `2`, затем `system left CLOSED, decision reset`, далее `device state=3`. Строки `decision CLOSED` нет.

### Складывание спящего телефона

Нажать кнопку питания, затем сложить. Ожидается `closed while asleep: waiting for system`, затем `device state=0` и `system already CLOSED, no request`. StateActivity не запускается, в logcat нет пробуждения с `reason=application`.

### Раскрытие спящего телефона

Ожидается `magnet opening`, `opening unconfirmed: waiting`, `device state=2`, `system left CLOSED, decision reset`, `magnet opening confirmed`, `device state=3`. Пробуждение в logcat с `reason=unfold_device`.

### Тап по внешнему экрану

Тап по внешнему экрану закрытого заблокированного телефона будит с `reason=tap` и `sec_touchscreen2`.

### Симуляция залипания «закрыто»

На раскрытом телефоне:

```sh
adb shell cmd device_state state 0
```

Ожидается через 700 мс `lid stuck closed: request OPENED`, `startActivity action=opened`, `requestState send state=3`, затем `OPENED refused: SecurityException` и `activity result OPENED success=false`. Прошивка отклоняет OPENED приложению и во сне, и при разблокированном экране: приложениям доступен только CLOSED.

Возврат:

```sh
adb shell cmd device_state state reset
```

После него `device state=3` и `system left CLOSED, decision reset`.

### Отмена неактивированного запроса

Если система сняла запрос до подтверждения диалога, ожидается `request canceled before activation, system state=0` и отсутствие повторных `requestState send` каждую секунду. На устройстве при автоподтверждении диалога воспроизвести не удалось: диалог подтверждается за 1 мс.

### Исправный датчик: служба не вмешивается

Условие: датчик Холла работает, служба включена. Первое складывание после включения службы уходит с запросом: доверие появляется, когда датчик в этом закрытии забрал состояние быстрее 1,2 с, а потом система сама раскрыла телефон (при раскрытии пишется `system left CLOSED, decision reset`). Дальше при каждом складывании с включённым экраном ожидается `closed while awake: waiting for the lid sensor`, затем `device state=0` и `system already CLOSED, no request`. Строк `decision CLOSED`, `requestState send` и `rear display dialog seen` нет, внешний экран включается так же быстро, как при выключенной службе.

Замер 25.12.2026 на сборке с этим правилом (датчик исправен, 7 складываний и 6 раскрытий с включённым экраном сразу после включения службы): первое складывание ушло с запросом, система сняла его через 332 мс после решения службы (`request canceled after activation, system state=0`). Остальные 6 складываний прошли без запроса: `closed while awake: waiting for the lid sensor`, через 264, 297, 321, 477, 550 и 882 мс `device state=0` и `system already CLOSED, no request`. В logcat за прогон один `requestStateInternal` от приложения, при шести следующих переходах в CLOSED снимать было нечего (`Attempted to cancel a null OverrideRequest`). Все 6 раскрытий шли через состояние 1 с записью `system left CLOSED, decision reset`, запросов по ложному раскрытию не было.

### Датчик перестал срабатывать

Условие: датчик Холла залип в «открыто» после периода исправной работы, служба включена. При первом складывании ожидается `closed while awake: waiting for the lid sensor`, через 1500 мс `lid sensor did not close: request CLOSED` и обычная последовательность запроса. Следующие складывания идут без выдержки.

Если датчик сообщил о раскрытии сам при сложенном телефоне, ожидается `device state=2` или `3` без `device state=1` перед ним, `system left CLOSED, decision reset`, через 2000 мс `system left CLOSED but the hinge stayed closed: request CLOSED`, затем `device state=0`. После этого внешний экран включается кнопкой питания и тапом.

Замер 25.12.2026: ложное раскрытие сымитировано на сложенном спящем телефоне подменой базового состояния (`adb shell cmd device_state base-state 3`, после опыта `adb shell cmd device_state base-state reset`). В журнале `device state=3` без `device state=1`, `system left CLOSED, decision reset`, через 1997 мс `system left CLOSED but the hinge stayed closed: request CLOSED`, диалог подтверждён, `device state=0` через 2345 мс после раскрытия. Прошивка разбудила телефон (`Waking up from Dozing ... reason=unfold_device`), поэтому запрос ушёл без повторной блокировки. Телефон остался заблокированным и уснул сам через 6,2 с после возврата CLOSED (`Going to sleep due to timeout`), запрос службы сон пережил. После снятия подмены система сняла запрос службы, состояние осталось 0. Настоящий самопроизвольный переход датчика на телефоне не наблюдался.

### Перехват, когда CLOSED держит датчик

Условие: служба включена, свой запрос CLOSED прожил больше 2 с и снят системой, потому что телефон закрыл сам датчик. На исправном датчике это имитируется с компьютера: на сложенном телефоне `adb shell cmd device_state base-state 3`, дождаться запроса службы и `device state=0`, через несколько секунд `adb shell cmd device_state base-state reset`. После включения экрана ожидается `another app holds CLOSED: waiting to take over`, через 1000 мс `taking over CLOSED from another app` и запрос, затем `rear display dialog asks to unfold generation=N window=W`, `rear display cancel click generation=N` и `request canceled before activation, system state=0`. Второго `taking over CLOSED from another app` нет. При раскрытии пишется `system left CLOSED, decision reset`; строк `decision CLOSED` и `request callback onRequestActivated` во время раскрытия нет.

Замер 25.12.2026 на сборке без отказа от приглашения: запрос перехвата остался ожидающим, диалог «Разложите телефон» с одной кнопкой «Отмена» висел на внешнем экране 6,8 с, до раскрытия. При раскрытии система активировала запрос сама (`request callback onRequestActivated` через 0,2 с после `device state=1`), служба сняла его по отсчёту hinge, и внутренний экран включился через 0,94 с после начала раскрытия вместо 0,44-0,82 с в прогоне того же дня.

Замер 25.12.2026 на сборке с отказом от приглашения (та же имитация, экран включён командой `adb shell input keyevent KEYCODE_WAKEUP` через 16 с после снятия подмены): `another app holds CLOSED: waiting to take over`, через 1000 мс `taking over CLOSED from another app`, StateActivity получила фокус на экране блокировки через 638 мс, `requestState send`, через 37 мс `rear display dialog asks to unfold generation=3 window=865`, через 1 мс `rear display cancel click generation=3` и в ту же миллисекунду `request canceled before activation, system state=0`. Второго перехвата и других запросов не было.

Раскрытие из сна на той же сборке, до выдержки шарнира, после такой же подготовки (свой запрос прожил 8,9 с и снят системой во сне, приглашения не было) показало, что состояние 1 бывает не всегда. Политика сообщила `newState=1`, но система зафиксировала сразу 2 (`Committing state: HALF_OPENED`), и колбэк состояния 1 приложению не пришёл. Признак чужого CLOSED поэтому остался: служба записала `closed while asleep: waiting for system`, после пробуждения прошивкой `wake: request CLOSED` и `decision CLOSED`. Запрос в систему не ушёл: отсчёт hinge 90° пришёл через 365 мс после состояния 2, а StateActivity получила фокус на экране блокировки через 607 мс, когда действие уже было снято (`request exception action expired or canceled`). При разблокированном телефоне фокус приходит за 28-84 мс, и запрос успел бы уйти.

Замер 25.12.2026 на сборке с выдержкой шарнира (та же подготовка, свой запрос прожил 34 с и снят системой во сне): система снова зафиксировала 2 без состояния 1. В журнале `device state=2`, через 7 мс `CLOSED ended on its own: waiting for the hinge`, отсчёт hinge 90° через 386 мс после состояния 2, `device state=3` через 742 мс. Строк `decision CLOSED` и `startActivity` нет, в logcat за это время нет `requestStateInternal`. Строка `wake: request CLOSED` при пробуждении прошивкой пишется, запроса за ней нет.

### Скачок датчика угла в сложенном телефоне

Условие: Холл залип в «открыто», служба включена. Если `hinge_angle` в сложенном телефоне выдаёт 180° сразу после 0°, ожидается `hinge opening held angle=180.0 holdMs=900`, затем при возврате к 0° `hinge bounce ignored angle=180.0 afterMs=N`. Строк `decision CANCEL` и `cancelStateRequest` между ними нет, внутренний экран не включается, спящий телефон не просыпается. Сырые отсчёты датчика видны в `adb shell dumpsys sensorservice`, раздел `hinge_angle Wakeup: last 50 events`: журнал пишет отсчёт только при смене зоны, а 90° и 180° относятся к одной зоне.

Обычное раскрытие удерживаться не должно: после отсчёта 90° сразу идёт `decision CANCEL`. Замер 22.12.2026 на сборке с этим правилом (Холл залип в «открыто», 8 складываний и 7 раскрытий, из них 2 раскрытия спящего телефона): строк `hinge opening held` нет, все 7 раскрытий начались с отсчёта 90°, от отсчёта до `cancelStateRequest send` 45-74 мс при включённом экране и 330 мс во сне, от `decision CLOSED` до `device state=0` 83-145 мс.

### Камера на сложенном телефоне

Условие: Холл залип в «открыто», служба включена, телефон сложен. После запуска камеры ожидается `request canceled after activation, system state=0`, `device state=5`, `another app holds device state 5, no request`; строк `decision CLOSED` нет, пока камера на экране. После выхода кнопкой «Домой» ожидается `device state=0`, `another app holds CLOSED: waiting to take over`, через 1000 мс `taking over CLOSED from another app`, `decision CLOSED`, `requestState send state=0`, `request callback onRequestActivated`. Если телефон заблокировать кнопкой питания прямо в камере, ожидается `device state=0`, затем `device state=2` или `3` без строки `system left CLOSED, decision reset` и сразу `decision CLOSED`.

Замер 22.12.2026 на сборке с первым правилом (состояние 5 не оспаривается): взаимное снятие запросов прекратилось, за 4 входа в камеру служба не отправила ни одного запроса, пока камера была на экране. До правила за 104 секунды logcat было по 52 запроса от службы и от камеры.

## Что не проверено

- Отказ от приглашения «Разложите телефон» проверен на телефоне в одном сценарии: перехват при включённом экране после имитации (замер в разделе «Перехват, когда CLOSED держит датчик»). Не проверены: отложенный отказ после `rear display dialog asks to unfold, system state=N: left alone`, блокировка `relock after unfold prompt` после отказа от запроса спящего телефона, приглашение на другом языке. Известные ограничения: раскрытие из сна система может зафиксировать сразу в 2, без состояния 1; тогда при признаке чужого CLOSED служба ждёт шарнир 1000 мс, и раскрытие, при котором шарнир молчит дольше, получит лишний запрос CLOSED; то же будет, если первый отсчёт шарнира после 0° сразу 180°: такой скачок удерживается 900 мс и вместе с задержкой отсчёта в выдержку не укладывается; если CLOSED перед раскрытием считался чужим, а шарнир молчит дольше 2000 мс после состояния 2 (очень медленное раскрытие), телефон на время уходит на внешний экран; блокировка после отказа сработает и тогда, когда экран в эти доли секунды включил пользователь; отказ может попасть в приглашение, показанное для другого приложения, если оно запросило rear display в те же миллисекунды; конец отклонённого запроса, которого планировщик не успел увидеть своим, оставляет окно 250 мс.
- Из уступки исправному датчику на телефоне проверена только основная ветка: датчик сработал в срок, запроса нет. Запрос после истёкшей выдержки (`lid sensor did not close: request CLOSED`) на телефоне не проверен, только модульными тестами: подменой состояния он не имитируется, первое физическое изменение крышки снимает подмену. Отмена ложного раскрытия проверена только на подмене базового состояния, настоящий самопроизвольный переход датчика с включённой службой не наблюдался. Время срабатывания исправного датчика известно по двум записям: 83-834 мс от решения службы на 7 складываниях 11.11.2026 и 264-882 мс на 7 складываниях 25.12.2026; служба ждёт 1500 мс и доверяет датчику, уложившемуся в 1200 мс. Признак ложного раскрытия (переход из 0 сразу в 2 или 3 без состояния 1) взят из одной записи 25.12.2026 и из двух снятий чужого CLOSED 22.12.2026; настоящее раскрытие шло через состояние 1 во всех 10 случаях при выключенной службе и во всех 6 раскрытиях прогона 25.12.2026 с включённой. Исключение найдено тем же вечером: одно раскрытие из сна система зафиксировала сразу в 2; от ложного раскрытия оно отличается только тем, что hinge подтверждает его в пределах 2000 мс (в замере через 365 мс). При подмене базового состояния прошивка будит спящий телефон, CLOSED уходит без повторной блокировки, и внешний экран горит до таймаута экрана блокировки (6 с в замере). Будит ли телефон настоящий самопроизвольный переход датчика, не установлено. Запрос по ложному раскрытию не уходит, пока действует запрет повторного CLOSED после неудачи или ручной отмены (до нового складывания) и запрет запросов во сне после снятия своего запроса системой (до включения экрана). Датчик, сработавший через 1500-1800 мс после решения службы, при первом таком складывании встречается с запросом, отправленным на сроке; после этого его не ждут, пока он снова не сработает быстрее 1200 мс. Если ложное раскрытие проходит через состояние 1 и система остаётся в 2 или 3, служба его не отменяет: так же выглядит настоящее медленное раскрытие.
- Перехват чужого CLOSED после выхода из камеры и запрос CLOSED после того, как система сняла чужой CLOSED при засыпании, на телефоне не проверены, только модульными тестами. На сборке без этих правил сложенный телефон 22.12.2026 дважды оставался на внутреннем экране: после сна по таймауту и после кнопки питания в камере.
- Раскрытие телефона при открытой камере службой не обрабатывается: камера остаётся на внешнем экране, см. [Камера и чужие запросы состояния](docs/behavior.md#камера-и-чужие-запросы-состояния).
- Удержание скачка `hinge_angle` с 0° на 180° на телефоне не наблюдалось: скачки идут сериями, вызвать их нечем. Проверено модульными тестами; на телефоне подтверждено только то, что обычные раскрытия не удерживаются. Раскрытие, при котором датчик пропустил бы 90° и магнитометр не сработал, на телефоне не встречалось.
- Правила раздела [Повторное складывание и приостановка процесса](docs/behavior.md#повторное-складывание-и-приостановка-процесса) и окно 250 мс после окончания своего запроса проверены только модульными тестами, на телефоне сборка с ними не запускалась. Не проверено: складывание сразу после раскрытия (ожидается `open abandoned: closed again` или новый `decision CLOSED` без `system left CLOSED, decision reset` между снятием и закрытием), строки `timer late` после раскрытия, отсутствие ложных `magnet opening false` и `direct action timeout after 3000ms` при паузе процесса, повторная блокировка `open abandoned asleep: relock`.
- Строки запуска и остановки из [Журнала событий](docs/behavior.md#журнал-событий) на телефоне не проверены. После перезагрузки с включённым переключателем и разблокировки ожидаются `process start pid=N`, `boot receiver action=BOOT_COMPLETED enabled=true`, `service onCreate`, `service start nullIntent=false action=null enabled=true` и `device state callback registered`; после выключения переключателя ожидаются `service switch enabled=false`, `service start nullIntent=false action=stop enabled=false`, `service stopSelf reason=released` и `service onDestroy enabled=false hasRequest=false`.
- Сценарии с залипшим в «открыто» датчиком Холла: складывание спящего телефона (выдержка 1 с, StateActivity включает экран, запрос CLOSED, подтверждение диалога, повторная блокировка, строки `closed while asleep: request CLOSED` и `relock after closed`), пробуждение и снятие запроса при раскрытии спящего телефона (WAKE и CANCEL по подтверждению, ожидаемая задержка 250-500 мс против живого датчика). Проверяются только на телефоне с неисправным датчиком: `cmd device_state base-state 3` держит подмену лишь до первого физического изменения крышки и для имитации не годится.
- Залипание «закрыто» приложением не лечится: OPENED отклонён, `hinge_angle` при залипшем «закрыто» всегда 0. Только adb: `cmd device_state state 3`, потом `state reset`.
- Расход батареи за сутки не замерялся; команды приведены в [Расходе ресурсов](docs/behavior.md#расход-ресурсов).
