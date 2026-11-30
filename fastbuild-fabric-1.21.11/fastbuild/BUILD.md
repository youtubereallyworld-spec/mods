# Как получить jar

## Вариант 1: GitHub (без установки чего-либо)
1. Создай репозиторий на github.com и загрузи в него все файлы из этой папки (включая .github).
2. Открой вкладку Actions -> build -> дождись зелёной галочки.
3. Внизу страницы запуска, в Artifacts, скачай fastbuild-jar. Внутри будет fastbuild-1.0.0.jar (не sources).
4. Положи jar в .minecraft/mods вместе с Fabric API.

## Вариант 2: локально
1. Установи JDK 21 и Gradle (или сгенерируй шаблон на fabricmc.net/develop и скопируй src/ в него).
2. В gradle.properties проверь версии yarn_mappings, loader_version, fabric_version на fabricmc.net/develop.
3. Выполни: gradle build
4. Jar лежит в build/libs/fastbuild-1.0.0.jar
