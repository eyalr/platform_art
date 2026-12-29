/*
 * Copyright (C) 2011 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

#include "utf.h"

#if defined(__AARCH64EL__)
#include <arm_neon.h>
#endif

#include <android-base/logging.h>
#include <android-base/stringprintf.h>
#include <android-base/strings.h>

#include "base/casts.h"
#include "utf-inl.h"

namespace art {

using android::base::StringAppendF;

// This is used only from debugger and test code.
size_t CountModifiedUtf8Chars(const char* utf8) {
  return CountModifiedUtf8Chars(utf8, strlen(utf8));
}

/*
 * This does not validate UTF8 rules (nor did older code). But it gets the right answer
 * for valid UTF-8 and that's fine because it's used only to size a buffer for later
 * conversion.
 *
 * Modified UTF-8 consists of a series of bytes up to 21 bit Unicode code points as follows:
 * U+0001  - U+007F   0xxxxxxx
 * U+0080  - U+07FF   110xxxxx 10xxxxxx
 * U+0800  - U+FFFF   1110xxxx 10xxxxxx 10xxxxxx
 * U+10000 - U+1FFFFF 11110xxx 10xxxxxx 10xxxxxx 10xxxxxx
 *
 * U+0000 is encoded using the 2nd form to avoid nulls inside strings (this differs from
 * standard UTF-8).
 * The four byte encoding converts to two utf16 characters.
 */
size_t CountModifiedUtf8Chars(const char* utf8, size_t byte_count) {
  DCHECK_LE(byte_count, strlen(utf8));
  size_t len = 0;
  const char* end = utf8 + byte_count;
  // Skip complete ASCII words. The first word with a high bit set and
  // any partial word start at a character boundary for the scalar decoder.
  while (byte_count >= 8u) {
    uint64_t word;
    __builtin_memcpy(&word, utf8, sizeof(word));
    if ((word & 0x8080808080808080ULL) != 0u) {
      break;
    }
    utf8 += 8;
    byte_count -= 8;
    len += 8;
  }
  for (; utf8 < end; ++utf8) {
    int ic = *utf8;
    len++;
    if (LIKELY((ic & 0x80) == 0)) {
      // One-byte encoding.
      continue;
    }
    // Two- or three-byte encoding.
    utf8++;
    if ((ic & 0x20) == 0) {
      // Two-byte encoding.
      continue;
    }
    utf8++;
    if ((ic & 0x10) == 0) {
      // Three-byte encoding.
      continue;
    }

    // Four-byte encoding: needs to be converted into a surrogate
    // pair.
    utf8++;
    len++;
  }
  return len;
}

// This is used only from debugger and test code.
void ConvertModifiedUtf8ToUtf16(uint16_t* utf16_data_out, const char* utf8_data_in) {
  while (*utf8_data_in != '\0') {
    const uint32_t ch = GetUtf16FromUtf8(&utf8_data_in);
    const uint16_t leading = GetLeadingUtf16Char(ch);
    const uint16_t trailing = GetTrailingUtf16Char(ch);

    *utf16_data_out++ = leading;
    if (trailing != 0) {
      *utf16_data_out++ = trailing;
    }
  }
}

void ConvertModifiedUtf8ToUtf16(uint16_t* utf16_data_out, size_t out_chars,
                                const char* utf8_data_in, size_t in_bytes) {
  const char* in_start = utf8_data_in;
  const char *in_end = utf8_data_in + in_bytes;
  uint16_t *out_p = utf16_data_out;

  if (LIKELY(out_chars == in_bytes)) {
    // Common case where all characters are ASCII.
    for (const char *p = in_start; p < in_end;) {
      // Safe even if char is signed because ASCII characters always have
      // the high bit cleared.
      *out_p++ = dchecked_integral_cast<uint16_t>(*p++);
    }
    return;
  }

#if defined(__AARCH64EL__)
  // A run of two-byte characters (including the modified encoding of U+0000)
  // can be widened eight at a time. Check all lead bytes before consuming it.
  if (in_bytes >= 16 && in_bytes == 2 * out_chars) {
    while (in_end - in_start >= 16) {
      const uint8x8x2_t bytes = vld2_u8(reinterpret_cast<const uint8_t*>(in_start));
      const uint8x8_t lead = bytes.val[0];
      if (vminv_u8(vceq_u8(vshr_n_u8(lead, 5), vdup_n_u8(6))) != 0xffu) {
        break;
      }
      const uint16x8_t high = vshll_n_u8(vand_u8(lead, vdup_n_u8(0x1f)), 6);
      const uint16x8_t low = vmovl_u8(vand_u8(bytes.val[1], vdup_n_u8(0x3f)));
      vst1q_u16(out_p, vorrq_u16(high, low));
      in_start += 16;
      out_p += 8;
    }
  } else if (in_bytes >= 24 && in_bytes == 3 * out_chars) {
    while (in_end - in_start >= 24) {
      const uint8x8x3_t bytes = vld3_u8(reinterpret_cast<const uint8_t*>(in_start));
      const uint8x8_t lead = bytes.val[0];
      if (vminv_u8(vceq_u8(vshr_n_u8(lead, 4), vdup_n_u8(0xe))) != 0xffu) {
        break;
      }
      const uint16x8_t high = vshlq_n_u16(vmovl_u8(lead), 12);
      const uint16x8_t middle = vshll_n_u8(vand_u8(bytes.val[1], vdup_n_u8(0x3f)), 6);
      const uint16x8_t low = vmovl_u8(vand_u8(bytes.val[2], vdup_n_u8(0x3f)));
      vst1q_u16(out_p, vorrq_u16(vorrq_u16(high, middle), low));
      in_start += 24;
      out_p += 8;
    }
  }
#endif

  // Keep the scalar decoder in the fallback loop even after adding the
  // vector paths above. This avoids a call for every remaining character.
#if defined(__AARCH64EL__) && defined(__clang__)
  [[clang::always_inline]]
#endif
  for (const char *p = in_start; p < in_end;) {
    const uint32_t ch = GetUtf16FromUtf8(&p);
    const uint16_t leading = GetLeadingUtf16Char(ch);
    const uint16_t trailing = GetTrailingUtf16Char(ch);

    *out_p++ = leading;
    if (trailing != 0) {
      *out_p++ = trailing;
    }
  }
}

void ConvertUtf16ToModifiedUtf8(char* utf8_out, size_t byte_count,
                                const uint16_t* utf16_in, size_t char_count) {
  if (LIKELY(byte_count == char_count)) {
    // Common case where all characters are ASCII.
    const uint16_t *utf16_end = utf16_in + char_count;
    for (const uint16_t *p = utf16_in; p < utf16_end;) {
      *utf8_out++ = dchecked_integral_cast<char>(*p++);
    }
    return;
  }

#if defined(__AARCH64EL__)
  // A two-byte character is either U+0000 or in the range U+0080..U+07FF.
  if (char_count >= 8 && byte_count == 2 * char_count && utf16_in[0] < 0x800u) {
    while (char_count >= 8) {
      const uint16x8_t chars = vld1q_u16(utf16_in);
      const uint16x8_t nonzero = vcgtq_u16(chars, vdupq_n_u16(0));
      const uint16x8_t adjusted = vsubq_u16(chars, vandq_u16(nonzero, vdupq_n_u16(0x80)));
      if (vmaxvq_u16(adjusted) >= 0x780u) {
        break;
      }
      const uint8x8x2_t bytes = {{
          vorr_u8(vshrn_n_u16(chars, 6), vdup_n_u8(0xc0)),
          vorr_u8(vand_u8(vmovn_u16(chars), vdup_n_u8(0x3f)), vdup_n_u8(0x80)),
      }};
      vst2_u8(reinterpret_cast<uint8_t*>(utf8_out), bytes);
      utf16_in += 8;
      char_count -= 8;
      utf8_out += 16;
    }
  } else if (char_count >= 8 && byte_count == 3 * char_count) {
    while (char_count >= 8) {
      const uint16x8_t chars = vld1q_u16(utf16_in);
      // Leave leading surrogates to the scalar path, which may pair them with
      // a trailing surrogate in the next block.
      const uint16x8_t leads = vceqq_u16(vshrq_n_u16(chars, 10), vdupq_n_u16(0x36));
      if (vminvq_u16(chars) < 0x800u || vmaxvq_u16(leads) != 0) {
        break;
      }
      const uint8x8_t low_mask = vdup_n_u8(0x3f);
      const uint8x8_t continuation = vdup_n_u8(0x80);
      const uint8x8x3_t bytes = {{
          vorr_u8(vmovn_u16(vshrq_n_u16(chars, 12)), vdup_n_u8(0xe0)),
          vorr_u8(vand_u8(vshrn_n_u16(chars, 6), low_mask), continuation),
          vorr_u8(vand_u8(vmovn_u16(chars), low_mask), continuation),
      }};
      vst3_u8(reinterpret_cast<uint8_t*>(utf8_out), bytes);
      utf16_in += 8;
      char_count -= 8;
      utf8_out += 24;
    }
  }
#endif

  // String contains non-ASCII characters.
  // FIXME: We should not emit 4-byte sequences. Bug: 192935764
  auto append = [&](char c) { *utf8_out++ = c; };
#if defined(__AARCH64EL__) && defined(__clang__)
  [[clang::always_inline]]
#endif
  ConvertUtf16ToUtf8</*kUseShortZero=*/ false,
                     /*kUse4ByteSequence=*/ true,
                     /*kReplaceBadSurrogates=*/ false>(utf16_in, char_count, append);
}

int32_t ComputeUtf16HashFromModifiedUtf8(const char* utf8, size_t utf16_length) {
  uint32_t hash = 0;
  while (utf16_length != 0u) {
    const uint32_t pair = GetUtf16FromUtf8(&utf8);
    const uint16_t first = GetLeadingUtf16Char(pair);
    hash = hash * 31 + first;
    --utf16_length;
    const uint16_t second = GetTrailingUtf16Char(pair);
    if (second != 0) {
      hash = hash * 31 + second;
      DCHECK_NE(utf16_length, 0u);
      --utf16_length;
    }
  }
  return static_cast<int32_t>(hash);
}

uint32_t ComputeModifiedUtf8Hash(const char* chars) {
  uint32_t hash = StartModifiedUtf8Hash();
  while (*chars != '\0') {
    hash = UpdateModifiedUtf8Hash(hash, *chars);
    ++chars;
  }
  return hash;
}

uint32_t ComputeModifiedUtf8Hash(std::string_view chars) {
  return UpdateModifiedUtf8Hash(StartModifiedUtf8Hash(), chars);
}

int CompareModifiedUtf8ToUtf16AsCodePointValues(const char* utf8, const uint16_t* utf16,
                                                size_t utf16_length) {
  for (;;) {
    if (*utf8 == '\0') {
      return (utf16_length == 0) ? 0 : -1;
    } else if (utf16_length == 0) {
      return 1;
    }

    const uint32_t pair = GetUtf16FromUtf8(&utf8);

    // First compare the leading utf16 char.
    const uint16_t lhs = GetLeadingUtf16Char(pair);
    const uint16_t rhs = *utf16++;
    --utf16_length;
    if (lhs != rhs) {
      return lhs > rhs ? 1 : -1;
    }

    // Then compare the trailing utf16 char. First check if there
    // are any characters left to consume.
    const uint16_t lhs2 = GetTrailingUtf16Char(pair);
    if (lhs2 != 0) {
      if (utf16_length == 0) {
        return 1;
      }

      const uint16_t rhs2 = *utf16++;
      --utf16_length;
      if (lhs2 != rhs2) {
        return lhs2 > rhs2 ? 1 : -1;
      }
    }
  }
}

size_t CountModifiedUtf8BytesInUtf16(const uint16_t* chars, size_t char_count) {
  if (char_count == 0u) {
    return 0u;
  }
  // FIXME: We should not emit 4-byte sequences. Bug: 192935764
  size_t result = 0;
#if defined(__clang__) && (defined(__aarch64__) || defined(__SSE2__))
  using Block = uint16_t __attribute__((vector_size(16)));
  // Each unit takes one byte, plus one for NUL or non-ASCII and another for
  // U+0800 and above. Charge the two-byte surrogate pair discount to the lead,
  // even when its trail is in the next block or the scalar tail.
  while (char_count > 8u) {
    Block current;
    Block next;
    __builtin_memcpy(&current, chars, sizeof(current));
    __builtin_memcpy(&next, chars + 1, sizeof(next));
    const auto two = (current - 1u) >= 0x7fu;
    const auto three = current >= 0x800u;
    const auto pair = ((current >> 10) == 0x36u) & ((next >> 10) == 0x37u);
    // True comparison lanes are -1.
    result += 8 + __builtin_reduce_add(pair + pair - two - three);
    chars += 8;
    char_count -= 8;
  }
#endif
  auto append = [&]([[maybe_unused]] char c) { ++result; };
  ConvertUtf16ToUtf8</*kUseShortZero=*/ false,
                     /*kUse4ByteSequence=*/ true,
                     /*kReplaceBadSurrogates=*/ false>(chars, char_count, append);
  return result;
}

static inline constexpr bool NeedsEscaping(uint16_t ch) {
  return (ch < ' ' || ch > '~');
}

std::string PrintableChar(uint16_t ch) {
  std::string result;
  result += '\'';
  if (NeedsEscaping(ch)) {
    StringAppendF(&result, "\\u%04x", ch);
  } else {
    result += static_cast<std::string::value_type>(ch);
  }
  result += '\'';
  return result;
}

std::string PrintableString(const char* utf8) {
  std::string result;
  result += '"';
  const char* p = utf8;
  size_t char_count = CountModifiedUtf8Chars(p);
  for (size_t i = 0; i < char_count; ++i) {
    uint32_t ch = GetUtf16FromUtf8(&p);
    if (ch == '\\') {
      result += "\\\\";
    } else if (ch == '\n') {
      result += "\\n";
    } else if (ch == '\r') {
      result += "\\r";
    } else if (ch == '\t') {
      result += "\\t";
    } else {
      const uint16_t leading = GetLeadingUtf16Char(ch);

      if (NeedsEscaping(leading)) {
        StringAppendF(&result, "\\u%04x", leading);
      } else {
        result += static_cast<std::string::value_type>(leading);
      }

      const uint32_t trailing = GetTrailingUtf16Char(ch);
      if (trailing != 0) {
        // All high surrogates will need escaping.
        StringAppendF(&result, "\\u%04x", trailing);
        // Account for the surrogate pair.
        ++i;
        DCHECK_LT(i, char_count);
      }
    }
  }
  result += '"';
  return result;
}

}  // namespace art
