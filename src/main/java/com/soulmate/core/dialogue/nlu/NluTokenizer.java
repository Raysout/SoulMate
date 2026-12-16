package com.soulmate.core.dialogue.nlu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fast zero-dependency RU/EN tokenizer with {@code ё -> е} normalization, polite-filler filtering,
 * lightweight stemming, number extraction, and Damerau-Levenshtein typo tolerance ({@code <= 1} on words {@code >= 5} chars).
 */
public final class NluTokenizer {
	private static final Pattern NUMBER_PATTERN = Pattern.compile("\\b(\\d{1,3})\\b");
	private static final Set<String> POLITE_FILLERS = Set.of(
			"пожалуйста", "плиз", "дружище", "друг", "подруга", "братан", "солнце", "эй", "слушай",
			"можешь", "сможешь", "давай", "ну", "же", "ли", "мне", "нам", "тут", "там", "немного", "чуть",
			"please", "pls", "hey", "buddy", "friend", "pal", "mate", "could", "can", "would", "just", "some", "a", "an", "the"
	);

	private NluTokenizer() {
	}

	public static String normalize(String raw) {
		if (raw == null || raw.isBlank()) {
			return "";
		}
		String lower = raw.toLowerCase(Locale.ROOT).replace('ё', 'е');
		StringBuilder sb = new StringBuilder(lower.length());
		boolean lastSpace = true;
		for (int i = 0; i < lower.length(); i++) {
			char c = lower.charAt(i);
			if (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '#') {
				sb.append(c);
				lastSpace = false;
			} else if (!lastSpace) {
				sb.append(' ');
				lastSpace = true;
			}
		}
		return sb.toString().trim();
	}

	public static List<String> tokenize(String normalized) {
		if (normalized == null || normalized.isEmpty()) {
			return List.of();
		}
		String[] parts = normalized.split("\\s+");
		List<String> out = new ArrayList<>(parts.length);
		for (String p : parts) {
			if (!p.isEmpty()) {
				out.add(p);
			}
		}
		return out;
	}

	public static List<String> stripFillers(List<String> tokens) {
		List<String> out = new ArrayList<>(tokens.size());
		for (String t : tokens) {
			if (!POLITE_FILLERS.contains(t)) {
				out.add(t);
			}
		}
		return out;
	}

	public static boolean containsCyrillic(String s) {
		if (s == null) {
			return false;
		}
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= '\u0400' && c <= '\u04FF') {
				return true;
			}
		}
		return false;
	}

	public static int extractCount(String normalized, int fallback) {
		if (normalized == null || normalized.isEmpty()) {
			return fallback;
		}
		Matcher m = NUMBER_PATTERN.matcher(normalized);
		if (m.find()) {
			try {
				int val = Integer.parseInt(m.group(1));
				if (val > 0) {
					return Math.min(val, 256);
				}
			} catch (NumberFormatException ignored) {
			}
		}
		return fallback;
	}

	/**
	 * Checks whether {@code normalized} contains a phrase or a fuzzy-matched token (Damerau-Levenshtein <= 1 on words >= 5 chars).
	 */
	public static boolean matchesPhraseOrFuzzy(String normalized, List<String> tokens, String pattern, boolean fuzzyEnabled) {
		if (pattern == null || pattern.isEmpty()) {
			return false;
		}
		if (pattern.indexOf(' ') >= 0) {
			return normalized.contains(pattern);
		}
		for (String tok : tokens) {
			if (tok.equals(pattern)) {
				return true;
			}
			int minStemLen = containsCyrillic(pattern) ? 3 : 4;
			if (pattern.length() >= minStemLen && tok.startsWith(pattern) && tok.length() <= pattern.length() + 4) {
				return true;
			}
			if (fuzzyEnabled && pattern.length() >= 5 && tok.length() >= 5
					&& Math.abs(tok.length() - pattern.length()) <= 1
					&& damerauLevenshteinAtMostOne(tok, pattern)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Ultra-fast O(n) check for Damerau-Levenshtein distance <= 1 (handles 1 substitution, insertion, deletion, or adjacent swap).
	 */
	public static boolean damerauLevenshteinAtMostOne(String a, String b) {
		int la = a.length();
		int lb = b.length();
		if (Math.abs(la - lb) > 1) {
			return false;
		}
		if (la == lb) {
			int diff = 0;
			int firstDiff = -1;
			for (int i = 0; i < la; i++) {
				if (a.charAt(i) != b.charAt(i)) {
					diff++;
					if (diff == 1) {
						firstDiff = i;
					} else if (diff == 2) {
						// Allow single adjacent transposition (e.g. "желеоз" <-> "железо")
						return i == firstDiff + 1
								&& a.charAt(firstDiff) == b.charAt(i)
								&& a.charAt(i) == b.charAt(firstDiff)
								&& a.substring(i + 1).equals(b.substring(i + 1));
					} else {
						return false;
					}
				}
			}
			return diff <= 1;
		}
		// Insertion / deletion of 1 character
		String shorter = la < lb ? a : b;
		String longer = la < lb ? b : a;
		int i = 0, j = 0, edits = 0;
		while (i < shorter.length() && j < longer.length()) {
			if (shorter.charAt(i) == longer.charAt(j)) {
				i++;
				j++;
			} else {
				edits++;
				if (edits > 1) {
					return false;
				}
				j++;
			}
		}
		return true;
	}
}
