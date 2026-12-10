package xyz.moeluoyu.tabskins;

/**
 * 一个皮肤源。
 * <p>urlTemplate 规则（按顺序判断）：
 * <ul>
 *   <li>local=true：视为相对游戏目录（或绝对）的文件路径模板</li>
 *   <li>含占位符 → 替换：{@code %s} / {@code {username}} / {@code {USERNAME}} → 玩家名，
 *       {@code {model}} → steve/alex，{@code {uuid}} → 玩家 UUID</li>
 *   <li>http(s) 纯 BaseUrl → 自动拼接 CSL/skinapi 标准接口
 *       {base}/getSkin?username=xx&type=xx</li>
 * </ul>
 */
public record SkinSource(String name, String urlTemplate, boolean local) {
	public SkinSource(String name, String urlTemplate) {
		this(name, urlTemplate, false);
	}
}
