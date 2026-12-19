package com.strada.game.world;

/**
 * Glyph outlines for the sign atlas lettering (sign-type.js shapes),
 * in a 100-unit cap-height space with SVG path commands.
 */
final class SignType {
    private SignType() {}

    static final java.util.Map<Character, Float> WIDTHS = new java.util.LinkedHashMap<>();
    static final java.util.Map<Character, String> PATHS = new java.util.LinkedHashMap<>();

    static {
        WIDTHS.put('A', 73f);
        PATHS.put('A', "M0 100 L27 0 H46 L73 100 H54 L49 79 H23 L18 100 Z M27 63 H45 L36 23 Z");
        WIDTHS.put('B', 65f);
        PATHS.put('B', "M2 0 H33 C51 0 62 10 62 26 Q62 41 50 47 C60 50 65 58 65 71 C65 87 55 100 35 100 H2 Z M20 16 V40 H33 Q44 40 44 28 Q44 16 32 16 Z M20 56 V84 H35 Q47 84 47 70 Q47 56 34 56 Z");
        WIDTHS.put('C', 66f);
        PATHS.put('C', "M65 27 L48 31 Q47 15 34 15 Q19 15 19 36 V64 Q19 85 34 85 Q46 85 48 69 L65 73 Q62 101 34 101 Q1 101 1 64 V36 Q1 -1 34 -1 Q61 -1 65 27 Z");
        WIDTHS.put('D', 67f);
        PATHS.put('D', "M2 0 H31 Q66 0 66 38 V62 Q66 100 31 100 H2 Z M20 16 V84 H30 Q48 84 48 62 V38 Q48 16 30 16 Z");
        WIDTHS.put('E', 60f);
        PATHS.put('E', "M2 0 H59 V16 H20 V40 H54 V56 H20 V84 H60 V100 H2 Z");
        WIDTHS.put('I', 22f);
        PATHS.put('I', "M2 0 H20 V100 H2 Z");
        WIDTHS.put('L', 57f);
        PATHS.put('L', "M2 0 H20 V84 H57 V100 H2 Z");
        WIDTHS.put('N', 70f);
        PATHS.put('N', "M2 0 H20 L51 64 V0 H68 V100 H50 L19 36 V100 H2 Z");
        WIDTHS.put('O', 69f);
        PATHS.put('O', "M1 36 Q1 -1 34.5 -1 Q68 -1 68 36 V64 Q68 101 34.5 101 Q1 101 1 64 Z M19 36 V64 Q19 85 34.5 85 Q50 85 50 64 V36 Q50 15 34.5 15 Q19 15 19 36 Z");
        WIDTHS.put('P', 65f);
        PATHS.put('P', "M2 0 H33 Q64 0 64 31 Q64 62 33 62 H20 V100 H2 Z M20 16 V46 H32 Q46 46 46 31 Q46 16 32 16 Z");
        WIDTHS.put('Q', 72f);
        PATHS.put('Q', "M1 36 Q1 -1 34.5 -1 Q68 -1 68 36 V64 Q68 80 61 89 L72 101 L61 111 L49 99 Q42 101 34 101 Q1 101 1 64 Z M19 36 V64 Q19 86 37 85 L27 74 L38 64 L48 75 Q50 70 50 64 V36 Q50 15 34.5 15 Q19 15 19 36 Z");
        WIDTHS.put('R', 69f);
        PATHS.put('R', "M2 0 H33 Q64 0 64 30 Q64 51 48 57 L69 100 H48 L30 61 H20 V100 H2 Z M20 16 V45 H32 Q46 45 46 30 Q46 16 32 16 Z");
        WIDTHS.put('S', 65f);
        PATHS.put('S', "M63 22 L47 28 Q43 15 31 15 Q19 15 19 26 Q19 35 34 40 L43 43 Q64 50 64 71 Q64 101 32 101 Q7 101 0 77 L16 70 Q21 85 33 85 Q46 85 46 73 Q46 63 32 59 L24 56 Q1 49 1 28 Q1 -1 32 -1 Q55 -1 63 22 Z");
        WIDTHS.put('T', 64f);
        PATHS.put('T', "M0 0 H64 V17 H41 V100 H23 V17 H0 Z");
        WIDTHS.put('U', 68f);
        PATHS.put('U', "M2 0 H20 V67 Q20 85 34 85 Q48 85 48 67 V0 H66 V67 Q66 101 34 101 Q2 101 2 67 Z");
        WIDTHS.put('V', 71f);
        PATHS.put('V', "M0 0 H19 L36 75 L52 0 H71 L45 100 H26 Z");
        WIDTHS.put('\u2019', 19f);
        PATHS.put('\u2019', "M0 0 H19 V17 L9 36 H0 L5 17 H0 Z");
        WIDTHS.put(' ', 27f);
        PATHS.put(' ', "");
        WIDTHS.put('0', 65f);
        PATHS.put('0', "M1 34 Q1 -1 32.5 -1 Q64 -1 64 34 V66 Q64 101 32.5 101 Q1 101 1 66 Z M19 34 V66 Q19 85 32.5 85 Q46 85 46 66 V34 Q46 15 32.5 15 Q19 15 19 34 Z");
        WIDTHS.put('1', 43f);
        PATHS.put('1', "M0 17 L25 0 H41 V100 H23 V21 L0 36 Z");
        WIDTHS.put('2', 61f);
        PATHS.put('2', "M0 26 Q4 -1 31 -1 Q60 -1 60 27 Q60 40 48 54 L24 84 H61 V100 H0 V85 L34 43 Q42 34 42 27 Q42 15 30 15 Q19 15 17 30 Z");
        WIDTHS.put('3', 62f);
        PATHS.put('3', "M2 0 H59 V15 L38 39 Q61 42 61 69 Q61 101 30 101 Q6 101 0 76 L16 70 Q19 85 30 85 Q43 85 43 70 Q43 54 28 54 H17 V40 L38 16 H2 Z");
        WIDTHS.put('4', 68f);
        PATHS.put('4', "M31 0 H50 L20 63 H40 V40 H57 V63 H68 V79 H57 V100 H40 V79 H0 V63 Z");
        WIDTHS.put('5', 62f);
        PATHS.put('5', "M5 0 H59 V16 H21 L20 37 Q25 33 34 33 Q61 33 61 67 Q61 101 30 101 Q6 101 0 76 L17 71 Q19 85 30 85 Q43 85 43 67 Q43 49 30 49 Q22 49 18 57 L2 54 Z");
        WIDTHS.put('6', 67f);
        PATHS.put('6', "M34 0 H55 L31 38 Q34 36 40 36 Q66 36 66 68 Q66 101 34 101 Q1 101 1 68 Q1 53 12 35 Z M19 68 Q19 85 34 85 Q48 85 48 68 Q48 51 34 51 Q19 51 19 68 Z");
        WIDTHS.put('7', 61f);
        PATHS.put('7', "M0 0 H61 V15 L26 100 H6 L42 17 H0 Z");
        WIDTHS.put('8', 66f);
        PATHS.put('8', "M1 71 Q1 54 15 47 Q4 41 4 27 Q4 -1 33 -1 Q62 -1 62 27 Q62 41 51 47 Q65 54 65 71 Q65 101 33 101 Q1 101 1 71 Z M22 27 Q22 39 33 39 Q44 39 44 27 Q44 15 33 15 Q22 15 22 27 Z M19 70 Q19 85 33 85 Q47 85 47 70 Q47 55 33 55 Q19 55 19 70 Z");
        WIDTHS.put('9', 67f);
        PATHS.put('9', "M33 100 H12 L36 62 Q33 64 27 64 Q1 64 1 32 Q1 -1 33 -1 Q66 -1 66 32 Q66 47 55 65 Z M48 32 Q48 15 33 15 Q19 15 19 32 Q19 49 33 49 Q48 49 48 32 Z");
        WIDTHS.put('k', 61f);
        PATHS.put('k', "M1 0 H18 V60 L39 28 H59 L37 58 L61 100 H41 L26 72 L18 83 V100 H1 Z");
        WIDTHS.put('m', 91f);
        PATHS.put('m', "M1 28 H17 V35 Q23 27 34 27 Q45 27 49 36 Q56 27 67 27 Q90 27 90 53 V100 H73 V54 Q73 42 64 42 Q54 42 54 54 V100 H37 V54 Q37 42 28 42 Q18 42 18 54 V100 H1 Z");
    }
}
