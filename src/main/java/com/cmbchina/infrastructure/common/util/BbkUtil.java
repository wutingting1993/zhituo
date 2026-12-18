package com.cmbchina.infrastructure.common.util;

import com.google.common.collect.ImmutableMap;
import java.util.Map;

/** 一级分行编号与中文名称映射。 */
public final class BbkUtil {
    public static final String HEAD_BRANCH_NAME = "总行";
    public static final String HEAD_BRANCH_ID = "100";

    private static final Map<String, String> BBK_NAME_TO_ID = ImmutableMap.<String, String>builder().put("北京分行", "110").put("广州分行", "120")
            .put("上海分行", "121").put("天津分行", "122").put("重庆分行", "123").put("沈阳分行", "124").put("南京分行", "125").put("武汉分行", "127").put("成都分行", "128")
            .put("西安分行", "129").put("石家庄分行", "311").put("唐山分行", "315").put("太原分行", "351").put("郑州分行", "371").put("大连分行", "411").put("长春分行", "431")
            .put("哈尔滨分行", "451").put("呼和浩特分行", "471").put("无锡分行", "510").put("苏州分行", "512").put("南通分行", "513").put("济南分行", "531").put("青岛分行", "532")
            .put("烟台分行", "535").put("合肥分行", "551").put("杭州分行", "571").put("宁波分行", "574").put("温州分行", "577").put("福州分行", "591").put("厦门分行", "592")
            .put("泉州分行", "595").put("长沙分行", "731").put("深圳分行", "755").put("佛山分行", "757").put("东莞分行", "769").put("南宁分行", "771").put("南昌分行", "791")
            .put("贵阳分行", "851").put("昆明分行", "871").put("海口分行", "898").put("兰州分行", "931").put("银川分行", "951").put("西宁分行", "972").put("乌鲁木齐分行", "991")
            .put(HEAD_BRANCH_NAME, HEAD_BRANCH_ID).build();

    private static final Map<String, String> BBK_ID_TO_NAME = reverse(BBK_NAME_TO_ID);

    private BbkUtil() {
    }

    public static String getBbkId(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "";
        }
        String normalized = value.trim();
        String id = BBK_NAME_TO_ID.get(normalized);
        if (id != null) {
            return id;
        }
        return BBK_ID_TO_NAME.containsKey(normalized) ? normalized : "";
    }

    public static String getBbkName(String bbkId) {
        if (bbkId == null || bbkId.trim().isEmpty()) {
            return HEAD_BRANCH_NAME;
        }
        return BBK_ID_TO_NAME.getOrDefault(bbkId.trim(), HEAD_BRANCH_NAME);
    }

    private static Map<String, String> reverse(Map<String, String> source) {
        ImmutableMap.Builder<String, String> builder = ImmutableMap.builder();
        source.forEach((name, id) -> builder.put(id, name));
        return builder.build();
    }
}
