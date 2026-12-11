# Projection Control — клиентский мод растяжения для Minecraft 26.3 (Fabric)

Три независимых слоя растяжения (соотношения сторон), горячие клавиши, меню с живым
предпросмотром и автосборка готового `.jar` на GitHub Actions.

| Параметр | Значение |
|---|---|
| Minecraft | **26.3** (необфусцированная версия — официальные имена Mojang, Yarn не нужен) |
| Загрузчик | Fabric Loader **0.20.1+** |
| Fabric API | **0.169.0+26.3** |
| Gradle-плагин | `net.fabricmc.fabric-loom` **1.19.7** (не `fabric-loom-remap`) |
| Gradle | 9.8.2 (wrapper в комплекте) |
| Java | **25** (`options.release = 25`) — её требуют MC 26.3, Fabric API и Loom 1.19.x |
| Сторона | только клиент (`"environment": "client"`) |
| Mod Menu | опционально (кнопка «Настроить»), `compileOnly` |
| Версия мода | 1.1.0 |

## Что умеет

* **V** — мгновенно включает/выключает мод прямо в игре. В Action Bar над хотбаром
  появляется зелёное `Растяжение: ВКЛ` или красное `Растяжение: ВЫКЛ`.
  Когда мод выключен — мир, интерфейс, мышь и руки мгновенно возвращаются к
  `1.00 x 1.00`; при повторном нажатии сохранённые значения восстанавливаются.
* **R** — открывает экран настроек (или кнопка «Настроить» в Mod Menu).
  Обе клавиши переназначаются в «Управление → Projection Control».
* Меню не ставит игру на паузу и не закрашивает фон — **живой предпросмотр**.

### Слои растяжения

1. **Мир (World / Camera)** — подменяются размеры проекции камеры
   (`Projection.width/height` = `w*sx`, `h*sy`). Так как из этой же проекции
   считаются фрустум отсечения и луч прицела, чанки не пропадают по краям, а
   прицел выделяет ровно тот блок, что под перекрестием.
2. **Интерфейс (GUI / HUD)** — поза всего интерфейса домножается на масштаб
   **вокруг центра экрана** (`translate(c) · scale(sx,sy) · translate(-c)`), а
   координаты курсора переводятся обратным преобразованием. Поэтому хотбар и
   прицел остаются по центру, меню растягиваются симметрично, а курсор попадает
   точно по кнопкам и слотам при любом растяжении.
3. **Прицел (Crosshair)** — отдельная пара коэффициентов. Поза домножается
   вокруг центра экрана только на время отрисовки перекрестия, поэтому прицел
   растягивается независимо от остального интерфейса и остаётся ровно в центре.
4. **Руки и предметы (First-Person)** — масштаб подменяется на аргументе позы у
   отрисовки руки и у отправки модели предмета. Настраивается отдельно:
   * **предмет в главной руке** — `handX/handY`;
   * **вторая (off) рука** — `offhandX/offhandY`;
   * **голая рука** без предмета — `bareHandX/bareHandY`.

   Масштаб модели в простой перспективе тождественен растяжению картинки, поэтому
   рука растягивается согласованно с миром, а анимации замаха/еды/арбалета не
   ломаются.

### Разрешение рендера (буст FPS)

Ползунок **Разрешение рендера** — `0.50..1.00` с шагом 5%. Кадр рисуется в
уменьшенный offscreen-таргет и растягивается на окно при `present`, то есть
картинка остаётся на весь экран, а пикселей меньше.

Чтобы интерфейс и курсор при этом не разъехались, уменьшаются **согласованно**
`windowRenderState.width/height` и `windowRenderState.guiScale`
(`guiScale' = floor(guiScale * k)`, `size' = logicalSize * guiScale'`). В 26.3
GUI-проекция считается как `width / guiScale`, поэтому логическое пространство
интерфейса остаётся прежним.

Ограничение: при масштабе интерфейса **1** уменьшать нечего (логическая единица
равна пикселю кадра) — настройка в этом случае не действует. Поставьте масштаб
интерфейса 2+ (по умолчанию в 26.3 он подбирается автоматически, обычно 2–3).

### Настройки

Экран открывается клавишей **R** (или кнопкой «Настроить» в Mod Menu).

* Переключатель **Вкл/Выкл** (синхронизирован с клавишей V).
* Ползунки `0.50..2.00` с шагом `0.01`, у каждого кнопки `−` / `+` и числовое
  значение: Мир X/Y, Интерфейс X/Y, Прицел X/Y, Предмет X/Y, Вторая рука X/Y,
  Голая рука X/Y.
* **Разрешение рендера** `0.50..1.00` (шаг 5%) — для FPS.
* У каждого слоя одна кнопка **Сброс** — возвращает оба его ползунка в `1.00`.
* **Пресеты**: `Сброс (16:9, всё 1.00)`, `4:3 растянутый` (1.33 × 1.00),
  `5:4 PvP` (1.25 × 1.00), `1:1 экстрим` (0.50 × 2.00). Пресет применяется ко
  всем слоям сразу, включая прицел и руки.
* **Названия настроек — на русском и английском**: `ru_ru.json` содержит полный
  русский перевод, `en_us.json` — английский; игра сама выбирает язык.
* Лейаут не пересекается: подпись слева, элементы управления справа, ширина
  колонки адаптивная; длинный список **прокручивается** колесом мыши, `↑`/`↓`
  и `PageUp`/`PageDown`, кнопка «Готово» всегда прижата к низу экрана.
* Всё автоматически сохраняется в `config/projection-control.json`
  (в том числе состояние вкл/выкл).

## Сборка

```bash
./gradlew build
```

Готовый файл: `build/libs/projection-control-1.1.0.jar` — кладём в `.minecraft/mods`
вместе с Fabric API для 26.3.

## Готовый `.jar` — где забрать

Мод уже собран на GitHub Actions в этом репозитории:

* **Release (проще всего)**: вкладка **Releases** → `Projection Control 1.1.0` →
  файл `projection-control-1.1.0.jar` (тег `pc-v1.1.0`).
* **Artifacts**: вкладка **Actions** → workflow **build projection-control** →
  любой успешный запуск → блок **Artifacts** → `projection-control-jar`.
* Проверка содержимого собранного jar (манифест + список файлов) лежит в
  [`ci/jar-contents.md`](ci/jar-contents.md).

Установка: положите `projection-control-1.1.0.jar` в `.minecraft/mods` рядом с
**Fabric API 0.169.0+26.3** (Fabric Loader 0.20.1+, Minecraft 26.3, Java 25).

## Как работает автосборка

В этом репозитории GitHub запускает workflow только из `.github/workflows` в
**корне**, поэтому сборкой мода (лежит в подпапке `projection-control-mod`)
занимается корневой файл `.github/workflows/projection-control-build.yml`.
Если вы вынесете мод в отдельный репозиторий — используйте
`projection-control-mod/.github/workflows/build.yml`, он самодостаточен.

Корневой workflow (`projection-control-build.yml`):

1. запускается на каждый push и Pull Request — на серверах GitHub выполняет
   `./gradlew build`;
2. кладёт готовый `.jar` в **Actions → выбранный запуск → Artifacts →
   `projection-control-jar`**;
3. при пуше тега `pc-v*` создаёт **Release** и прикрепляет `.jar` туда.

Локальная проверка того же самого:

```bash
cd projection-control-mod
./gradlew build      # нужен JDK 25: его требуют Loom 1.19.x и MC 26.3
```

### Как залить проект в свой репозиторий

Из этой папки (`projection-control-mod`):

```bash
git init
git add .
git commit -m "Projection Control: Fabric client mod for Minecraft 26.3"
git branch -M main
git remote add origin https://github.com/ВАШ_ЛОГИН/ВАШ_РЕПОЗИТОРИЙ.git
git push -u origin main
```

Затем: вкладка **Actions** → запуск **build** → **Artifacts** → `projection-control-jar`.
Или создайте релиз с прикреплённым jar:

```bash
git tag pc-v1.1.0
git push origin pc-v1.0.1
```

После этого `.jar` появится на вкладке **Releases**.

## Структура

```
.github/workflows/build.yml                 автосборка + артефакт + релиз по тегу
build.gradle  settings.gradle  gradle.properties
gradlew  gradlew.bat  gradle/wrapper/*      Gradle 9.8.2 wrapper
src/main/resources/fabric.mod.json          клиентский мод, entrypoints client + modmenu
src/main/resources/projection-control.mixins.json
src/main/resources/assets/projection-control/lang/en_us.json   английские названия
src/main/resources/assets/projection-control/lang/ru_ru.json   русские названия
src/main/java/com/trigalem/projectioncontrol/
  ProjectionControl.java                    константы, логгер
  ProjectionControlClient.java              точка входа, две клавиши, Action Bar
  ProjectionControlConfig.java              JSON-конфиг (config/projection-control.json)
  StretchState.java                         «эффективные» коэффициенты (1.00 при выключении)
  render/GuiStretch.java                    математика слоя интерфейса и мыши
  ui/StretchConfigScreen.java               экран настроек: прокрутка, строки, пресеты
  ui/widget/ValueSlider.java                ползунок с шагом и точным выводом
  render/RenderResolution.java              согласованное снижение разрешения кадра
  integration/ProjectionControlModMenu.java опциональная точка входа Mod Menu
  mixin/CameraMixin.java                    слой 1: проекция мира + отсечение + прицел
  mixin/GuiGraphicsExtractorMixin.java      слой 2: поза интерфейса
  mixin/MouseHandlerMixin.java              слой 2: координаты курсора
  mixin/CrosshairMixin.java                 слой 3: прицел (отдельно от GUI)
  mixin/HandRenderMixin.java                слой 4: предмет / вторая рука / голая рука
  mixin/GameRendererResolutionMixin.java    разрешение рендера (буст FPS)
```

## Лицензия

MIT (см. `LICENSE`).
