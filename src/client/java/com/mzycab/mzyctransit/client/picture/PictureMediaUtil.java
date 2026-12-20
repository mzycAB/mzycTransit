package com.mzycab.mzyctransit.client.picture;

import java.util.Locale;

/** 媒体 id → 合法 ResourceLocation 路径片段（只保留小写字母、数字、下划线、点、横线，并附加哈希防重）。 */
final class PictureMediaUtil {
	private PictureMediaUtil() {
	}

	static String safeKey(String id) {
		StringBuilder builder = new StringBuilder();
		String lower = id == null ? "" : id.toLowerCase(Locale.ROOT);
		for (int i = 0; i < lower.length() && builder.length() < 24; i++) {
			char c = lower.charAt(i);
			if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.') {
				builder.append(c);
			} else {
				builder.append('_');
			}
		}
		if (builder.length() == 0) {
			builder.append("media");
		}
		builder.append('_').append(Integer.toUnsignedString(id == null ? 0 : id.hashCode(), 16));
		return builder.toString();
	}
}