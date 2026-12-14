# Сторонние компоненты

MIT в корне относится к авторскому коду «Дня Евы». Сторонние компоненты сохраняют собственные условия; MIT не заменяет их лицензии.

- В `app/src/main/assets/zone-map/` включены JavaScript, worker и CSS MapLibre GL JS. Полный исходный файл лицензий и уведомлений сохранён без изменений: [LICENSE.txt](app/src/main/assets/zone-map/LICENSE.txt). Тот же файл присутствует в опубликованном APK.
- Карта показывает атрибуцию источников. Данные OpenStreetMap: [участники OpenStreetMap и условия использования](https://www.openstreetmap.org/copyright). Запасной источник: [OpenFreeMap](https://openfreemap.org/). Онлайн-карты и календарные источники не включаются в MIT-разрешение на авторский код.
- Gradle Wrapper и Android Gradle Plugin используются для сборки; их версии и источники зависимостей объявлены в `gradle/wrapper/gradle-wrapper.properties`, `build.gradle` и `settings.gradle`.
