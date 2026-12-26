package com.yaman.keyboard.ime

// مولّد من رسم التصاميم الأصلية: خط كل خلفية، وألوان نصها، ومجموعات حروفها المتصلة.
internal object KeyboardDesignArtData {
    val all: List<KeyboardDesignArtSpec> = listOf(
        // حديقة الزهور
        KeyboardDesignArtSpec(
            id = "design_01",
            arabicFont = "cairo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF2B1A0C.toInt(),
            rows = listOf(listOf(DesignGroup(4, 455), DesignGroup(3, 339), DesignGroup(4, 455)), listOf(DesignGroup(4, 455), DesignGroup(3, 339), DesignGroup(4, 455)), listOf(DesignGroup(5, 514), DesignGroup(5, 514))),
        ),
        // ليلة النجوم
        KeyboardDesignArtSpec(
            id = "design_02",
            arabicFont = "baloo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFFFFF4CF.toInt(),
            rows = listOf(listOf(DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(2, 223)), listOf(DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(3, 305), DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // أعماق البحر
        KeyboardDesignArtSpec(
            id = "design_03",
            arabicFont = "marhey",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF063B57.toInt(),
            rows = listOf(listOf(DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(1, 107)), listOf(DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(1, 107)), listOf(DesignGroup(2, 200), DesignGroup(2, 200), DesignGroup(2, 200), DesignGroup(2, 200), DesignGroup(2, 200))),
        ),
        // بتلات الورد
        KeyboardDesignArtSpec(
            id = "design_04",
            arabicFont = "el-messiri",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF6D1038.toInt(),
            rows = listOf(listOf(DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223)), listOf(DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(2, 223)), listOf(DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // غروب الصحراء
        KeyboardDesignArtSpec(
            id = "design_05",
            arabicFont = "cairo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF4A1F0A.toInt(),
            rows = listOf(listOf(DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(2, 223)), listOf(DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(2, 223)), listOf(DesignGroup(3, 305), DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // أوراق الغابة
        KeyboardDesignArtSpec(
            id = "design_06",
            arabicFont = "baloo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF173D22.toInt(),
            rows = listOf(listOf(DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(2, 223)), listOf(DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(2, 223)), listOf(DesignGroup(4, 409), DesignGroup(3, 305), DesignGroup(3, 305))),
        ),
        // غيوم الحلوى
        KeyboardDesignArtSpec(
            id = "design_07",
            arabicFont = "marhey",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF4B2A63.toInt(),
            rows = listOf(listOf(DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(2, 223)), listOf(DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223)), listOf(DesignGroup(2, 200), DesignGroup(2, 200), DesignGroup(2, 200), DesignGroup(2, 200), DesignGroup(2, 200))),
        ),
        // خلية العسل
        KeyboardDesignArtSpec(
            id = "design_08",
            arabicFont = "lalezar",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF4D2D00.toInt(),
            rows = listOf(listOf(DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107)), listOf(DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107)), listOf(DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96))),
        ),
        // أضواء النيون
        KeyboardDesignArtSpec(
            id = "design_09",
            arabicFont = "cairo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFFE9E2FF.toInt(),
            rows = listOf(listOf(DesignGroup(4, 455), DesignGroup(4, 455), DesignGroup(3, 339)), listOf(DesignGroup(4, 455), DesignGroup(4, 455), DesignGroup(3, 339)), listOf(DesignGroup(3, 305), DesignGroup(4, 409), DesignGroup(3, 305))),
        ),
        // الزخرفة الملكية
        KeyboardDesignArtSpec(
            id = "design_10",
            arabicFont = "el-messiri",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFFFFE6A3.toInt(),
            rows = listOf(listOf(DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(2, 223)), listOf(DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // رخام هادئ
        KeyboardDesignArtSpec(
            id = "design_11",
            arabicFont = "cairo",
            letterColor = 0xFF1F2933.toInt(),
            plainTextColor = 0xFF1F2933.toInt(),
            rows = listOf(listOf(DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107)), listOf(DesignGroup(4, 455), DesignGroup(3, 339), DesignGroup(4, 455)), listOf(DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // ألوان مائية
        KeyboardDesignArtSpec(
            id = "design_12",
            arabicFont = "baloo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF3D2C5E.toInt(),
            rows = listOf(listOf(DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(2, 223)), listOf(DesignGroup(2, 223), DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(2, 223)), listOf(DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(2, 200), DesignGroup(3, 305))),
        ),
        // فوانيس رمضان
        KeyboardDesignArtSpec(
            id = "design_13",
            arabicFont = "el-messiri",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFFFFE9B0.toInt(),
            rows = listOf(listOf(DesignGroup(4, 455), DesignGroup(4, 455), DesignGroup(3, 339)), listOf(DesignGroup(4, 455), DesignGroup(4, 455), DesignGroup(3, 339)), listOf(DesignGroup(3, 305), DesignGroup(4, 409), DesignGroup(3, 305))),
        ),
        // ثلج الشتاء
        KeyboardDesignArtSpec(
            id = "design_14",
            arabicFont = "baloo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF0B3A5E.toInt(),
            rows = listOf(listOf(DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107)), listOf(DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107)), listOf(DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96))),
        ),
        // رحلة الفضاء
        KeyboardDesignArtSpec(
            id = "design_15",
            arabicFont = "baloo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFFE8E0FF.toInt(),
            rows = listOf(listOf(DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(4, 455), DesignGroup(3, 339), DesignGroup(4, 455)), listOf(DesignGroup(3, 305), DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // أوراق الخريف
        KeyboardDesignArtSpec(
            id = "design_16",
            arabicFont = "el-messiri",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF4A250C.toInt(),
            rows = listOf(listOf(DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(3, 339)), listOf(DesignGroup(5, 514), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // قلوب وردية
        KeyboardDesignArtSpec(
            id = "design_17",
            arabicFont = "marhey",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF8A1347.toInt(),
            rows = listOf(listOf(DesignGroup(5, 571), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(2, 223), DesignGroup(4, 455), DesignGroup(3, 339), DesignGroup(2, 223)), listOf(DesignGroup(3, 305), DesignGroup(3, 305), DesignGroup(4, 409))),
        ),
        // قمم الجبال
        KeyboardDesignArtSpec(
            id = "design_18",
            arabicFont = "cairo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF14233D.toInt(),
            rows = listOf(listOf(DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(4, 455), DesignGroup(3, 339), DesignGroup(4, 455)), listOf(DesignGroup(3, 305), DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // خشب وأصالة
        KeyboardDesignArtSpec(
            id = "design_19",
            arabicFont = "el-messiri",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF3D2010.toInt(),
            rows = listOf(listOf(DesignGroup(4, 455), DesignGroup(4, 455), DesignGroup(3, 339)), listOf(DesignGroup(4, 455), DesignGroup(4, 455), DesignGroup(3, 339)), listOf(DesignGroup(3, 305), DesignGroup(4, 409), DesignGroup(3, 305))),
        ),
        // شعاع الشمس
        KeyboardDesignArtSpec(
            id = "design_20",
            arabicFont = "lalezar",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF5C2B00.toInt(),
            rows = listOf(listOf(DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(3, 339)), listOf(DesignGroup(5, 514), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // دوائر مرحة
        KeyboardDesignArtSpec(
            id = "design_21",
            arabicFont = "marhey",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF053B45.toInt(),
            rows = listOf(listOf(DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107)), listOf(DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107), DesignGroup(1, 107)), listOf(DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96), DesignGroup(1, 96))),
        ),
        // هندسة عصرية
        KeyboardDesignArtSpec(
            id = "design_22",
            arabicFont = "cairo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFFE2E8F0.toInt(),
            rows = listOf(listOf(DesignGroup(5, 571), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(2, 223), DesignGroup(4, 455), DesignGroup(3, 339), DesignGroup(2, 223)), listOf(DesignGroup(3, 305), DesignGroup(3, 305), DesignGroup(4, 409))),
        ),
        // مخمل أحمر
        KeyboardDesignArtSpec(
            id = "design_23",
            arabicFont = "el-messiri",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFFFFE6A3.toInt(),
            rows = listOf(listOf(DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(4, 455), DesignGroup(3, 339), DesignGroup(4, 455)), listOf(DesignGroup(3, 305), DesignGroup(2, 200), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
        // فاكهة الصيف
        KeyboardDesignArtSpec(
            id = "design_24",
            arabicFont = "baloo",
            letterColor = 0xFFFFFFFF.toInt(),
            plainTextColor = 0xFF6B2D00.toInt(),
            rows = listOf(listOf(DesignGroup(2, 223), DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(3, 339)), listOf(DesignGroup(3, 339), DesignGroup(3, 339), DesignGroup(2, 223), DesignGroup(3, 339)), listOf(DesignGroup(5, 514), DesignGroup(3, 305), DesignGroup(2, 200))),
        ),
    )
}
