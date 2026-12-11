# Projection Control — клиентский мод растяжения для Minecraft 26.3 (Fabric)

Три независимых слоя растяжения (соотношения сторон), горячие клавиши, меню с живым
предпросмотром и автосборка готового `.jar` на GitHub Actions.

| Параметр | Значение |
|---|---|
| Minecraft | **26.3** (необфусцированная версия — официальные имена Mojang, Yarn не нужен) |
| Загрузчик | Fabric Loader **0.20.1+** |
| Fabric API | **0.169.0+26.3** |
| Gradle-плагин | `net.fabricmc.fabric-loom` **1.19** (не `fabric-loom-remap`) |
| Gradle | 9.8.2 (wrapper в комплекте) |
| Java | **25** (`options.release = 25`) — её требуют MC 26.3, Fabric API и Loom 1.19.x |
| Сторона | только клиент (`"environment": "client"`) |
| Mod Menu | опционально (кнопка «Настроить»), `compileOnly` |

## Что умеет

* **V** — мгновенно включает/выключает мод прямо в игре. В Action Bar над хотбаром
  появляется зелёное `Растяжение: ВКЛ` или красное `Растяжение: ВЫКЛ`.
  Когда мод выключен — мир, интерфейс, мышь и руки мгновенно возвращаются к
  `1.00 x 1.00`; при повторном нажатии сохранённые значения восстанавливаются.
* **R** — открывает экран настроек (или кнопка «Настроить» в Mod Menu).
  Обе клавиши переназначаются в «Управление → Projection Control».
* Меню не ставит игру на паузу и не закрашивает фон — **живой предпросмотр**.

### Три слоя

1. **Мир (World / Camera)** — подменяются размеры проекции камеры
   (`Projection.width/height` = `w*sx`, `h*sy`). Так как из этой же проекции
   считаются фрустум отсечения и луч прицела, чанки не пропадают по краям, а
   прицел выделяет ровно тот блок, что под перекрестием.
2. **Интерфейс (GUI / HUD)** — поза всего интерфейса домножается на масштаб
   **вокруг центра экрана** (`translate(c) · scale(sx,sy) · translate(-c)`), а
   координаты курсора переводятся обратным преобразованием. Поэтому хотбар и
   прицел остаются по центру, меню растягиваются симметрично, а курсор попадает
   точно по кнопкам и слотам при любом растяжении.
3. **Руки и предметы (First-Person)** — вокруг отрисовки рук делается парный
   `pushPose/scale(handX, handY, 1)/popPose`. Масштаб модели в простой перспективе
   тождественен растяжению картинки, поэтому рука растягивается согласованно с
   миром, а анимации замаха/еды/арбалета не ломаются.

### Настройки

* Крупная кнопка-переключатель Вкл/Выкл (синхронизирована с клавишей V).
* Шесть ползунков: Мир X/Y, Интерфейс X/Y, Рука X/Y — диапазон `0.50..2.00`, шаг `0.01`.
* У каждого ползунка своя кнопка **Сброс** (в `1.00`).
* Пресеты: **16:9 Сброс**, **4:3 Растянутый**, **5:4 PvP**, **1:1 Экстрим**
  (`1:1 Экстрим` = 0.50 по X и 2.00 по Y).
* Всё автоматически сохраняется в `config/projection-control.json`
  (в том числе состояние вкл/выкл).

## Сборка

```bash
./gradlew build
```

Готовый файл: `build/libs/projection-control-1.0.0.jar` — кладём в `.minecraft/mods`
вместе с Fabric API для 26.3.

## Автосборка на GitHub и получение `.jar`

Файл `.github/workflows/build.yml`:

1. запускается на каждый push и Pull Request — на серверах GitHub выполняет
   `./gradlew build`;
2. кладёт готовый `.jar` в **Actions → выбранный запуск → Artifacts →
   `projection-control-jar`**;
3. при пуше тега `v*` создаёт **Release** и прикрепляет `.jar` туда.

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
git tag v1.0.0
git push origin v1.0.0
```

После этого `.jar` появится на вкладке **Releases**.

## Структура

```
.github/workflows/build.yml                 автосборка + артефакт + релиз по тегу
build.gradle  settings.gradle  gradle.properties
gradlew  gradlew.bat  gradle/wrapper/*      Gradle 9.8.2 wrapper
src/main/resources/fabric.mod.json          клиентский мод, entrypoints client + modmenu
src/main/resources/projection-control.mixins.json
src/main/resources/assets/projection-control/lang/en_us.json
src/main/java/com/trigalem/projectioncontrol/
  ProjectionControl.java                    константы, логгер
  ProjectionControlClient.java              точка входа, две клавиши, Action Bar
  ProjectionControlConfig.java              JSON-конфиг (config/projection-control.json)
  StretchState.java                         «эффективные» коэффициенты (1.00 при выключении)
  render/GuiStretch.java                    математика слоя интерфейса и мыши
  ui/StretchConfigScreen.java               экран настроек, ползунки, пресеты
  integration/ProjectionControlModMenu.java опциональная точка входа Mod Menu
  mixin/CameraMixin.java                    слой 1: проекция мира + отсечение + прицел
  mixin/GuiGraphicsExtractorMixin.java      слой 2: поза интерфейса
  mixin/MouseHandlerMixin.java              слой 2: координаты курсора
  mixin/HandRenderMixin.java                слой 3: руки и предметы
```

## Лицензия

MIT (см. `LICENSE`).
