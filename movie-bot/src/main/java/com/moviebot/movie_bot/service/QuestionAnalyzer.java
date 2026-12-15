package com.moviebot.movie_bot.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 질문의 종류(추천 요청, 내용 묘사, 제목 질문)와 장르를 구분
// 작은 LLM은 이 구분을 자주 틀려서 규칙으로 처리
final class QuestionAnalyzer {

    // 예: "공포 영화 추천해줘", "볼만한 영화 있어?"
    private static final Pattern RECOMMENDATION = Pattern.compile(
            "추천|볼\\s*만한|뭐\\s*볼|영화\\s*(뭐|뭐가)\\s*있|(같은|비슷한)\\s*(영화|작품)(?!야|이|인|냐|지)"
    );

    // 예: "인터스텔라 같은 영화 추천해줘", "인셉션이랑 비슷한 영화"
    private static final Pattern SIMILAR = Pattern.compile(
            "^(?:영화\\s+)?(.+?)\\s*(?:이랑|랑|와|과|하고)?\\s*(?:같은|비슷한)\\s*(?:영화|작품|거|것)"
    );

    // 장르는 아니지만 영화의 소재를 나타내는 말. 예: "우주 영화", "좀비 영화"
    private static final Pattern SUBJECT = Pattern.compile(
            "(우주|외계인|로봇|귀신|마법|히어로|좀비|공룡|괴물|동물|강아지|고양이|스포츠|실화)\\s*영화$"
    );

    // 예: "공룡이 나오는 영화", "무서운 영화" ("재밌는 영화야?"처럼 영화를 평가하는 질문은 제외)
    private static final Pattern DESCRIPTION = Pattern.compile(
            "\\S*[는은한운된픈긴인던른]\\s+(영화|이야기|작품)(?!야|이|인|냐|지)"
    );

    // 특정 영화의 정보를 묻는 말. 예: "너의 이름은 영화 줄거리"
    private static final Pattern MOVIE_INFO = Pattern.compile(
            "감독|배우|출연|줄거리|평점|개봉|누구|언제|정보|내용|알려"
    );

    // 질문에 나오는 단어 → TMDB 장르 ID
    private static final Map<String, Integer> GENRES = new LinkedHashMap<>();

    static {
        addGenre(27, "공포", "호러", "무서운");
        addGenre(10749, "로맨스", "로맨틱", "멜로", "사랑", "연애");
        addGenre(35, "코미디", "코믹", "웃긴");
        addGenre(878, "sf", "공상과학");
        addGenre(16, "애니");
        addGenre(28, "액션");
        addGenre(14, "판타지");
        addGenre(53, "스릴러", "반전");
        addGenre(80, "범죄", "조폭");
        addGenre(9648, "미스터리", "추리");
        addGenre(10752, "전쟁");
        addGenre(10751, "가족");
        addGenre(36, "역사", "사극");
        addGenre(10402, "음악", "뮤지컬");
        addGenre(12, "모험");
        addGenre(99, "다큐");
        addGenre(37, "서부");
        addGenre(18, "드라마", "슬픈", "감동");
    }

    private QuestionAnalyzer() {
    }

    private static void addGenre(int genreId, String... words) {
        for (String word : words) {
            GENRES.put(word, genreId);
        }
    }

    // 영화를 추천해 달라는 질문인지
    static boolean isRecommendation(String question) {
        return RECOMMENDATION.matcher(question).find();
    }

    // 제목 없이 영화의 내용이나 장르를 설명한 질문인지
    static boolean isDescription(String question) {
        if (MOVIE_INFO.matcher(question).find()) {
            return false;
        }

        return DESCRIPTION.matcher(question).find()
                || SUBJECT.matcher(question.strip()).find()
                || (!findGenres(question).isEmpty() && question.strip().endsWith(" 영화"));
    }

    // "OO 같은 영화"에서 기준이 되는 영화 제목 (없으면 빈 문자열)
    static String findSimilarTitle(String question) {
        Matcher matcher = SIMILAR.matcher(question.strip());

        return matcher.find() ? matcher.group(1).strip() : "";
    }

    // 한국 영화를 찾는 질문인지
    static boolean isKoreanMovie(String question) {
        return question.contains("한국") || question.contains("국내");
    }

    // 질문에 나온 장르 (최대 2개)
    static List<Integer> findGenres(String question) {
        String lower = question.toLowerCase();

        return GENRES.entrySet().stream()
                .filter(entry -> lower.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .distinct()
                .limit(2)
                .toList();
    }
}
