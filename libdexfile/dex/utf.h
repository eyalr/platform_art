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

#ifndef ART_LIBDEXFILE_DEX_UTF_H_
#define ART_LIBDEXFILE_DEX_UTF_H_

#include <stddef.h>
#include <stdint.h>

#include <string>
#include <string_view>
#include <type_traits>

#if defined(__aarch64__)
#include <arm_neon.h>
#elif defined(__SSE2__)
#include <emmintrin.h>
#endif

#include "base/macros.h"

/*
 * All UTF-8 in art is actually modified UTF-8. Mostly, this distinction
 * doesn't matter.
 *
 * See http://en.wikipedia.org/wiki/UTF-8#Modified_UTF-8 for the details.
 */
namespace art {

/*
 * Returns the number of UTF-16 characters in the given modified UTF-8 string.
 */
size_t CountModifiedUtf8Chars(const char* utf8);
size_t CountModifiedUtf8Chars(const char* utf8, size_t byte_count);

/*
 * Convert from Modified UTF-8 to UTF-16.
 */
void ConvertModifiedUtf8ToUtf16(uint16_t* utf16_out, const char* utf8_in);
void ConvertModifiedUtf8ToUtf16(uint16_t* utf16_out, size_t out_chars,
                                const char* utf8_in, size_t in_bytes);

/*
 * Compare two modified UTF-8 strings as UTF-16 code point values in a non-locale sensitive manner
 */
ALWAYS_INLINE int CompareModifiedUtf8ToModifiedUtf8AsUtf16CodePointValues(const char* utf8_1,
                                                                          const char* utf8_2);

/*
 * Compare a null-terminated modified UTF-8 string with a UTF-16 string (not null-terminated)
 * as code point values in a non-locale sensitive manner.
 */
int CompareModifiedUtf8ToUtf16AsCodePointValues(const char* utf8, const uint16_t* utf16,
                                                size_t utf16_length);

/*
 * Helper template for converting UTF-16 to UTF-8 and similar encodings.
 *
 * Template arguments:
 *    kUseShortZero: Encode U+0000 as a single byte with value 0 (otherwise emit 0xc0 0x80).
 *    kUse4ByteSequence: Encode valid surrogate pairs as a 4-byte sequence.
 *    kReplaceBadSurrogates: Replace unmatched surrogates with '?' (otherwise use 3-byte sequence).
 *                           Must be false if kUse4ByteSequence is false.
 *    Append: The type of the `append` functor. Should be deduced automatically.
 *
 * Encoding               kUseShortZero kUse4ByteSequence kReplaceBadSurrogates
 * UTF-8                  true          true              true
 * Modified UTF8          false         false             n/a
 * JNI GetStringUTFChars  false         true              false
 */
template <bool kUseShortZero, bool kUse4ByteSequence, bool kReplaceBadSurrogates, typename Append>
void ConvertUtf16ToUtf8(const uint16_t* utf16, size_t char_count, Append&& append);

/*
 * Returns the number of modified UTF-8 bytes needed to represent the given
 * UTF-16 string.
 */
size_t CountModifiedUtf8BytesInUtf16(const uint16_t* chars, size_t char_count);

/*
 * Convert from UTF-16 to Modified UTF-8. Note that the output is _not_
 * NUL-terminated. You probably need to call CountModifiedUtf8BytesInUtf16 before calling
 * this anyway, so if you want a NUL-terminated string, you know where to
 * put the NUL byte.
 */
void ConvertUtf16ToModifiedUtf8(char* utf8_out, size_t byte_count,
                                const uint16_t* utf16_in, size_t char_count);

#if defined(__aarch64__) || defined(__SSE2__)
namespace detail {

#if defined(__aarch64__)
NO_INLINE inline int32_t ComputeUtf16HashSimd(const void* data, size_t char_count, bool compressed) {
#else
template <typename Char>
NO_INLINE int32_t ComputeUtf16HashSimd(const Char* chars, size_t char_count) {
#endif
  constexpr uint32_t k31_2 = 31u * 31u;
  constexpr uint32_t k31_4 = k31_2 * k31_2;
  constexpr uint32_t k31_8 = k31_4 * k31_4;
#if defined(__SSE2__)
  constexpr uint32_t k31_6 = k31_4 * k31_2;
  const __m128i multiplier = _mm_set1_epi32(static_cast<int32_t>(k31_8));
  const __m128i pair_weights = _mm_set1_epi32((1 << 16) | 31);

  // Form four two-character hashes in each eight-character block. Keep the
  // even and odd pairs in separate vectors so PMULUDQ can multiply the low
  // 32 bits of each 64-bit lane directly.
  __m128i even = _mm_setzero_si128();
  __m128i odd = _mm_setzero_si128();
  do {
    __m128i words;
    if constexpr (sizeof(Char) == 1) {
      __m128i bytes = _mm_setzero_si128();
      __builtin_memcpy(&bytes, chars, 8);
      words = _mm_unpacklo_epi8(bytes, _mm_setzero_si128());
    } else {
      __builtin_memcpy(&words, chars, sizeof(words));
      words = _mm_xor_si128(words, _mm_set1_epi16(INT16_MIN));
    }
    __m128i pairs = _mm_madd_epi16(words, pair_weights);
    if constexpr (sizeof(Char) == 2) {
      // Undo the bias used to place the unsigned inputs in the signed 16-bit range.
      pairs = _mm_add_epi32(pairs, _mm_set1_epi32(32768 * (31 + 1)));
    }
    even = _mm_add_epi32(_mm_mul_epu32(even, multiplier), pairs);
    odd = _mm_add_epi32(_mm_mul_epu32(odd, multiplier), _mm_srli_epi64(pairs, 32));
    chars += 8;
    char_count -= 8;
  } while (char_count >= 8);

  // Weight the pair hashes in Java's polynomial order and sum the low lanes.
  even = _mm_mul_epu32(even, _mm_set_epi32(0, k31_2, 0, k31_6));
  odd = _mm_mul_epu32(odd, _mm_set_epi32(0, 1, 0, k31_4));
  const __m128i sums = _mm_add_epi32(even, odd);
  uint32_t hash = _mm_cvtsi128_si32(_mm_add_epi32(sums, _mm_srli_si128(sums, 8)));
  while (char_count--) {
    hash = hash * 31u + *chars++;
  }
#else
  constexpr uint32_t k31_3 = k31_2 * 31u;
  constexpr uint32_t k31_16 = k31_8 * k31_8;
  constexpr uint32_t kWeights[] = {k31_3, k31_2, 31u, 1u};

  // Keep four independent chains, one lane per position in a 16-unit block.
  uint32x4_t first = vdupq_n_u32(0);
  uint32x4_t second = vdupq_n_u32(0);
  uint32x4_t third = vdupq_n_u32(0);
  uint32x4_t fourth = vdupq_n_u32(0);
  // Select the load width once. Both loops share the reduction and final weights.
  auto accumulate = [&](uint16x8_t lo, uint16x8_t hi) {
    first = vaddw_u16(vmulq_n_u32(first, k31_16), vget_low_u16(lo));
    second = vaddw_high_u16(vmulq_n_u32(second, k31_16), lo);
    third = vaddw_u16(vmulq_n_u32(third, k31_16), vget_low_u16(hi));
    fourth = vaddw_high_u16(vmulq_n_u32(fourth, k31_16), hi);
  };
  if (compressed) {
    const auto* bytes = static_cast<const uint8_t*>(data);
    do {
      const uint8x16_t block = vld1q_u8(bytes);
      accumulate(vmovl_u8(vget_low_u8(block)), vmovl_high_u8(block));
      bytes += 16;
      char_count -= 16;
    } while (char_count >= 16);
    data = bytes;
  } else {
    const auto* words = static_cast<const uint16_t*>(data);
    do {
      const uint16x8x2_t block = vld1q_u16_x2(words);
      accumulate(block.val[0], block.val[1]);
      words += 16;
      char_count -= 16;
    } while (char_count >= 16);
    data = words;
  }

  // Fold the halves, then the quarters, in Java polynomial order modulo 2^32.
  first = vmlaq_n_u32(third, first, k31_8);
  second = vmlaq_n_u32(fourth, second, k31_8);
  const uint32x4_t folded = vmlaq_n_u32(second, first, k31_4);
  uint32_t hash = vaddvq_u32(vmulq_u32(folded, vld1q_u32(kWeights)));
  auto finish = [&](auto* tail) {
    while (char_count--) {
      hash = hash * 31u + *tail++;
    }
  };
  if (compressed) {
    finish(static_cast<const uint8_t*>(data));
  } else {
    finish(static_cast<const uint16_t*>(data));
  }
#endif
  return static_cast<int32_t>(hash);
}

}  // namespace detail
#endif

/*
 * The java.lang.String hashCode() algorithm.
 */
template<typename MemoryType>
int32_t ComputeUtf16Hash(const MemoryType* chars, size_t char_count) {
  static_assert(std::is_same_v<MemoryType, char> ||
                std::is_same_v<MemoryType, uint8_t> ||
                std::is_same_v<MemoryType, uint16_t>);
  using UnsignedMemoryType = std::make_unsigned_t<MemoryType>;
#if defined(__aarch64__) || defined(__SSE2__)
#if defined(__aarch64__)
  // Three compressed blocks amortize the reduction. Keep short UTF-16 names scalar.
  constexpr size_t kSimdThreshold = sizeof(MemoryType) == 1 ? 48 : 64;
#else
  constexpr size_t kSimdThreshold = 8;
#endif
  if (char_count >= kSimdThreshold) {
#if defined(__aarch64__)
    return detail::ComputeUtf16HashSimd(chars, char_count, sizeof(MemoryType) == 1);
#else
    return detail::ComputeUtf16HashSimd(
        reinterpret_cast<const UnsignedMemoryType*>(chars), char_count);
#endif
  }
#endif
  uint32_t hash = 0;
  while (char_count--) {
    hash = hash * 31 + static_cast<UnsignedMemoryType>(*chars++);
  }
  return static_cast<int32_t>(hash);
}

int32_t ComputeUtf16HashFromModifiedUtf8(const char* utf8, size_t utf16_length);

// Compute a hash code of a modified UTF-8 string. Not the standard java hash since it returns a
// uint32_t and hashes individual chars instead of codepoint words.
uint32_t ComputeModifiedUtf8Hash(const char* chars);
uint32_t ComputeModifiedUtf8Hash(std::string_view chars);

// The starting value of a modified UTF-8 hash.
constexpr uint32_t StartModifiedUtf8Hash() {
  return 0u;
}

// Update a modified UTF-8 hash with one character.
ALWAYS_INLINE
inline uint32_t UpdateModifiedUtf8Hash(uint32_t hash, char c) {
  return hash * 31u + static_cast<uint8_t>(c);
}

// Update a modified UTF-8 hash with characters of a `std::string_view`.
ALWAYS_INLINE
inline uint32_t UpdateModifiedUtf8Hash(uint32_t hash, std::string_view chars) {
  for (char c : chars) {
    hash = UpdateModifiedUtf8Hash(hash, c);
  }
  return hash;
}

/*
 * Retrieve the next UTF-16 character or surrogate pair from a UTF-8 string.
 * single byte, 2-byte and 3-byte UTF-8 sequences result in a single UTF-16
 * character (possibly one half of a surrogate) whereas 4-byte UTF-8 sequences
 * result in a surrogate pair. Use GetLeadingUtf16Char and GetTrailingUtf16Char
 * to process the return value of this function.
 *
 * Advances "*utf8_data_in" to the start of the next character.
 *
 * WARNING: If a string is corrupted by dropping a '\0' in the middle
 * of a multi byte sequence, you can end up overrunning the buffer with
 * reads (and possibly with the writes if the length was computed and
 * cached before the damage). For performance reasons, this function
 * assumes that the string being parsed is known to be valid (e.g., by
 * already being verified). Most strings we process here are coming
 * out of dex files or other internal translations, so the only real
 * risk comes from the JNI NewStringUTF call.
 */
uint32_t GetUtf16FromUtf8(const char** utf8_data_in);

/**
 * Gets the leading UTF-16 character from a surrogate pair, or the sole
 * UTF-16 character from the return value of GetUtf16FromUtf8.
 */
ALWAYS_INLINE uint16_t GetLeadingUtf16Char(uint32_t maybe_pair);

/**
 * Gets the trailing UTF-16 character from a surrogate pair, or 0 otherwise
 * from the return value of GetUtf16FromUtf8.
 */
ALWAYS_INLINE uint16_t GetTrailingUtf16Char(uint32_t maybe_pair);

// Returns a printable (escaped) version of a character.
std::string PrintableChar(uint16_t ch);

// Returns an ASCII string corresponding to the given UTF-8 string.
// Java escapes are used for non-ASCII characters.
std::string PrintableString(const char* utf8);

}  // namespace art

#endif  // ART_LIBDEXFILE_DEX_UTF_H_
