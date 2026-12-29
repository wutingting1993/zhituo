package com.cmbchina.infrastructure.common.util;

import com.google.common.collect.ImmutableBiMap;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableTable;
import java.util.List;

/** 分行编号、中文名称及直属下级机构映射。 */
public final class BbkUtil {
    public static final String HEAD_BRANCH_NAME = "总行";
    public static final String HEAD_BRANCH_ID = "100";

    private static final ImmutableTable<String, String, String> CHILD_BRANCHES = ImmutableTable.<String, String, String>builder()
            .put("771", "772", "柳州分行").put("577", "587", "瑞安支行").put("510", "610", "宜兴支行").put("510", "511", "江阴支行").put("411", "416", "锦州分行")
            .put("411", "417", "营口分行").put("851", "850", "遵义分行").put("851", "858", "六盘水分行").put("120", "763", "清远分行").put("120", "759", "湛江分行")
            .put("531", "537", "济宁分行").put("531", "638", "聊城分行").put("531", "546", "东营分行").put("531", "543", "滨州分行").put("531", "539", "临沂分行")
            .put("531", "533", "淄博分行").put("791", "793", "上饶分行").put("791", "797", "赣州分行").put("791", "798", "景德镇分行").put("791", "792", "九江分行")
            .put("574", "576", "台州分行").put("128", "981", "绵阳分行").put("128", "830", "泸州分行").put("128", "983", "乐山分行").put("591", "594", "莆田分行")
            .put("591", "597", "龙岩分行").put("591", "598", "三明分行").put("591", "593", "福建自贸试验区福州片区分行").put("591", "589", "宁德分行")
            .put("371", "377", "南阳分行").put("371", "372", "安阳分行").put("371", "379", "洛阳分行").put("371", "374", "许昌分行").put("592", "596", "漳州分行")
            .put("592", "599", "福建自贸试验区厦门片区分行").put("129", "918", "宝鸡分行").put("129", "912", "榆林分行").put("129", "910", "咸阳分行")
            .put("571", "572", "湖州分行").put("571", "579", "金华分行").put("571", "575", "绍兴分行").put("571", "573", "嘉兴分行").put("571", "581", "浙江自贸试验区舟山分行")
            .put("571", "570", "衢州分行").put("551", "554", "淮南分行").put("551", "556", "安庆分行").put("551", "561", "淮北分行").put("551", "555", "马鞍山分行")
            .put("551", "553", "芜湖分行").put("551", "564", "六安分行").put("757", "760", "中山分行").put("757", "750", "江门分行").put("127", "717", "宜昌分行")
            .put("127", "719", "十堰分行").put("127", "716", "荆州分行").put("127", "714", "黄石分行").put("127", "710", "襄阳分行").put("127", "712", "孝感分行")
            .put("127", "713", "黄冈分行").put("731", "738", "娄底分行").put("731", "733", "株洲分行").put("731", "734", "衡阳分行").put("731", "732", "湘潭分行")
            .put("471", "472", "包头分行").put("471", "470", "呼伦贝尔分行").put("471", "477", "鄂尔多斯分行").put("124", "412", "鞍山分行").put("124", "427", "盘锦分行")
            .put("124", "415", "丹东分行").put("124", "413", "抚顺分行").put("991", "993", "石河子分行").put("532", "536", "潍坊分行").put("532", "603", "日照分行")
            .put("125", "515", "盐城分行").put("125", "612", "镇江分行").put("125", "518", "连云港分行").put("125", "516", "徐州分行").put("125", "613", "江都支行")
            .put("125", "514", "扬州分行").put("125", "519", "常州分行").put("125", "523", "泰州分行").put("431", "432", "吉林分行").put("431", "435", "通化分行")
            .put("351", "358", "吕梁分行").put("351", "349", "朔州分行").put("351", "356", "晋城分行").put("451", "459", "大庆分行").put("311", "316", "廊坊分行")
            .put("122", "130", "天津滨海分行").put("122", "330", "天津自由贸易试验区分行").put("755", "657", "深圳前海分行").put("755", "103", "总行部门业务会计后台")
            .put("755", "102", "深圳总行大厦营业部").put("755", "752", "惠州分行").put("755", "656", "珠海分行").put("123", "528", "重庆涪陵分行").put("871", "888", "丽江分行")
            .put("871", "874", "曲靖分行").put("871", "873", "红河分行").put("535", "631", "威海分行").put("898", "899", "三亚分行").put("121", "322", "上海自贸试验区分行")
            .put("110", "111", "北京城市副中心分行").put("110", "112", "河北雄安分行").build();

    private static final ImmutableBiMap<String, String> BBK_NAME_TO_ID = branchNames();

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
        return BBK_NAME_TO_ID.inverse().containsKey(normalized) ? normalized : "";
    }

    public static String getBbkName(String bbkId) {
        if (bbkId == null || bbkId.trim().isEmpty()) {
            return HEAD_BRANCH_NAME;
        }
        return BBK_NAME_TO_ID.inverse().getOrDefault(bbkId.trim(), HEAD_BRANCH_NAME);
    }

    public static List<String> branchIds(String id) {
        if (id == null) {
            return ImmutableList.of();
        }
        return ImmutableList.<String>builder().add(id).addAll(CHILD_BRANCHES.row(id).keySet()).build();
    }

    private static ImmutableBiMap<String, String> branchNames() {
        ImmutableBiMap.Builder<String, String> builder = ImmutableBiMap.<String, String>builder().put("北京分行", "110").put("广州分行", "120")
                .put("上海分行", "121").put("天津分行", "122").put("重庆分行", "123").put("沈阳分行", "124").put("南京分行", "125").put("武汉分行", "127").put("成都分行", "128")
                .put("西安分行", "129").put("石家庄分行", "311").put("唐山分行", "315").put("太原分行", "351").put("郑州分行", "371").put("大连分行", "411").put("长春分行", "431")
                .put("哈尔滨分行", "451").put("呼和浩特分行", "471").put("无锡分行", "510").put("苏州分行", "512").put("南通分行", "513").put("济南分行", "531")
                .put("青岛分行", "532").put("烟台分行", "535").put("合肥分行", "551").put("杭州分行", "571").put("宁波分行", "574").put("温州分行", "577").put("福州分行", "591")
                .put("厦门分行", "592").put("泉州分行", "595").put("长沙分行", "731").put("深圳分行", "755").put("佛山分行", "757").put("东莞分行", "769").put("南宁分行", "771")
                .put("南昌分行", "791").put("贵阳分行", "851").put("昆明分行", "871").put("海口分行", "898").put("兰州分行", "931").put("银川分行", "951").put("西宁分行", "972")
                .put("乌鲁木齐分行", "991").put(HEAD_BRANCH_NAME, HEAD_BRANCH_ID);
        CHILD_BRANCHES.cellSet().forEach(cell -> builder.put(cell.getValue(), cell.getColumnKey()));
        return builder.build();
    }
}
