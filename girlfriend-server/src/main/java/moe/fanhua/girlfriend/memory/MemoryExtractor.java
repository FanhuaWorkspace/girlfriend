package moe.fanhua.girlfriend.memory;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 候选记忆抽取（规则实现，v1）。
 *
 * 选择规则而非模型调用：零额外成本、确定性、可单测。
 * 代价是召回有限——模型抽取列为 P2（见 ROADMAP 技术债）。
 */
@Component
public class MemoryExtractor {

    private static final Pattern PREFERENCE = Pattern.compile(
            "我(很|比较|特别|一直|平时|一般|通常|现在|主要)?(都|也|还是)?"
                    + "(喜欢|偏好|习惯|讨厌|不喜欢|常用|用的是|只用|用|使用)");

    private static final Pattern FACT = Pattern.compile(
            "我(最近|现在|平时|一直)?(是|叫|在做|住在|来自|在(学|做|写|研究|开发|搞)|的(工作|职业|专业))");

    private static final Pattern EVENT = Pattern.compile(
            "(明天|后天|下周|下个月|周[一二三四五六日天]|\\d{1,2}月\\d{1,2}[日号]|\\d{4}-\\d{2}-\\d{2})"
                    + ".{0,12}(要|得|准备|需要|交|截止|开会|考试|出差)");

    private static final Pattern RELATIONSHIP = Pattern.compile(
            "(我们|咱俩|你和我).{0,8}(约定|说好|以后|每次|记住)");

    private static final Pattern EXPLICIT_REMEMBER = Pattern.compile("(记住|记一下|别忘了|帮我记)");

    private static final Pattern SENSITIVE = Pattern.compile(
            "\\d{17}[\\dXx]"                      // 身份证
                    + "|\\d{16,19}"                 // 银行卡
                    + "|1[3-9]\\d{9}"               // 手机号
                    + "|(密码|验证码|口令|私钥|密钥)");

    public List<MemoryCandidate> extract(String text) {
        List<MemoryCandidate> result = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return result;
        }
        String normalized = text.strip();
        boolean sensitive = isSensitive(normalized);
        String content = truncate(normalized, 200);

        if (EXPLICIT_REMEMBER.matcher(normalized).find()) {
            result.add(new MemoryCandidate(MemoryType.FACT, content, 0.9, 0.8, sensitive));
            return result;
        }
        // 疑问句不是陈述，抽取会污染记忆（例如「我用什么语言好」）
        if (isQuestion(normalized)) {
            return result;
        }
        if (PREFERENCE.matcher(normalized).find()) {
            result.add(new MemoryCandidate(MemoryType.PREFERENCE, content, 0.7, 0.65, sensitive));
        }
        if (EVENT.matcher(normalized).find()) {
            result.add(new MemoryCandidate(MemoryType.EVENT, content, 0.65, 0.6, sensitive));
        }
        if (RELATIONSHIP.matcher(normalized).find()) {
            result.add(new MemoryCandidate(MemoryType.RELATIONSHIP, content, 0.6, 0.55, sensitive));
        }
        if (result.isEmpty() && FACT.matcher(normalized).find()) {
            result.add(new MemoryCandidate(MemoryType.FACT, content, 0.6, 0.55, sensitive));
        }
        return result;
    }

    public boolean isSensitive(String text) {
        return text != null && SENSITIVE.matcher(text).find();
    }

    boolean isQuestion(String text) {
        return text.contains("？") || text.contains("?") || text.contains("什么")
                || text.contains("怎么") || text.contains("哪") || text.endsWith("吗");
    }

    private String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
