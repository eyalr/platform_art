/*
 * Copyright (C) 2026 The Android Open Source Project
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

public class Main {
  private static int effects;

  /// CHECK-START-ARM64: int Main.$noinline$findByte(byte[], int) loop_optimization (after)
  /// CHECK: Arm64ArraySearchChunk
  static int $noinline$findByte(byte[] a, int needle) {
    for (int i = 0; i < a.length; ++i) {
      if (a[i] == needle) {
        return i;
      }
    }
    return -1;
  }

  /// CHECK-START-ARM64: int Main.$noinline$findChar(char[], int) loop_optimization (after)
  /// CHECK: Arm64ArraySearchChunk
  static int $noinline$findChar(char[] a, int needle) {
    for (int i = 0; i < a.length; ++i) {
      if (needle == a[i]) {
        return i;
      }
    }
    return -1;
  }

  /// CHECK-START-ARM64: int Main.$noinline$findWithEffects(byte[], int) loop_optimization (after)
  /// CHECK-NOT: Arm64ArraySearchChunk
  static int $noinline$findWithEffects(byte[] a, int needle) {
    for (int i = 0; i < a.length; ++i) {
      ++effects;
      if (a[i] == needle) {
        return i;
      }
    }
    return -1;
  }

  /// CHECK-START-ARM64: int Main.$noinline$findWithStart(char[], int, int) loop_optimization (after)
  /// CHECK-NOT: Arm64ArraySearchChunk
  static int $noinline$findWithStart(char[] a, int needle, int start) {
    for (int i = start; i < a.length; ++i) {
      if (a[i] == needle) {
        return i;
      }
    }
    return -1;
  }

  /// CHECK-START-ARM64: int Main.$noinline$findAfterLocalStore(int, int, int) loop_optimization (after)
  /// CHECK: Arm64ArraySearchChunk
  /// CHECK-START-ARM64: int Main.$noinline$findAfterLocalStore(int, int, int) load_store_elimination (after)
  /// CHECK: ArraySet
  /// CHECK: Arm64ArraySearchChunk
  static int $noinline$findAfterLocalStore(int length, int hit, int needle) {
    byte[] a = new byte[length];
    a[hit] = (byte) needle;
    for (int i = 0; i < a.length; ++i) {
      if (a[i] == needle) {
        return i;
      }
    }
    return -1;
  }

  /// CHECK-START-ARM64: int Main.$noinline$findWithShortLimit(char[], int) loop_optimization (after)
  /// CHECK-NOT: Arm64ArraySearchChunk
  static int $noinline$findWithShortLimit(char[] a, int needle) {
    for (int i = 0; i < a.length - 1; ++i) {
      if (a[i] == needle) {
        return i;
      }
    }
    return -1;
  }

  private static void expect(int expected, int actual) {
    if (expected != actual) {
      throw new AssertionError("expected " + expected + ", got " + actual);
    }
  }

  public static void main(String[] args) {
    for (int length = 0; length <= 96; ++length) {
      byte[] bytes = new byte[length];
      char[] chars = new char[length];
      expect(-1, $noinline$findByte(bytes, -127));
      expect(-1, $noinline$findChar(chars, 0xff81));
      for (int hit = length - 1; hit >= 0; --hit) {
        bytes[hit] = (byte) 0x81;
        chars[hit] = (char) 0xff81;
        expect(hit, $noinline$findByte(bytes, -127));
        expect(hit, $noinline$findChar(chars, 0xff81));
        expect(-1, $noinline$findByte(bytes, 0x81));
        expect(-1, $noinline$findChar(chars, 0x1ff81));
        expect(-1, $noinline$findChar(chars, -127));
      }
    }

    for (int length : new int[] {4, 5, 7, 8, 9, 15, 16, 17}) {
      byte[] bytes = new byte[length];
      char[] chars = new char[length];
      bytes[3] = Byte.MIN_VALUE;
      chars[3] = Character.MAX_VALUE;
      expect(3, $noinline$findByte(bytes, Byte.MIN_VALUE));
      expect(3, $noinline$findChar(chars, Character.MAX_VALUE));
      bytes[2] = Byte.MIN_VALUE;
      chars[2] = Character.MAX_VALUE;
      expect(2, $noinline$findByte(bytes, Byte.MIN_VALUE));
      expect(2, $noinline$findChar(chars, Character.MAX_VALUE));
    }

    for (int length : new int[] {1, 7, 8, 9, 15, 16, 17, 31, 32, 33}) {
      byte[] bytes = new byte[length];
      char[] chars = new char[length];
      bytes[0] = Byte.MIN_VALUE;
      bytes[length - 1] = Byte.MIN_VALUE;
      chars[0] = Character.MAX_VALUE;
      chars[length - 1] = Character.MAX_VALUE;
      expect(0, $noinline$findByte(bytes, Byte.MIN_VALUE));
      expect(0, $noinline$findChar(chars, Character.MAX_VALUE));
      expect(-1, $noinline$findByte(bytes, Byte.MIN_VALUE + 256));
      expect(-1, $noinline$findChar(chars, -1));
      if (length > 1) {
        bytes[0] = Byte.MAX_VALUE;
        chars[0] = 0;
        expect(length - 1, $noinline$findByte(bytes, Byte.MIN_VALUE));
        expect(length - 1, $noinline$findChar(chars, Character.MAX_VALUE));
      }
    }

    try {
      $noinline$findByte(null, 1);
      throw new AssertionError("missing byte[] null check");
    } catch (NullPointerException expected) {
    }
    try {
      $noinline$findChar(null, 1);
      throw new AssertionError("missing char[] null check");
    } catch (NullPointerException expected) {
    }
    try {
      $noinline$findWithStart(new char[] {1}, 1, -1);
      throw new AssertionError("missing negative start bounds check");
    } catch (ArrayIndexOutOfBoundsException expected) {
    }

    expect(15, $noinline$findAfterLocalStore(34, 15, -101));
    expect(16, $noinline$findAfterLocalStore(34, 16, -101));
    expect(33, $noinline$findAfterLocalStore(34, 33, -101));
    expect(-1, $noinline$findAfterLocalStore(34, 16, 155));

    char[] excludedLast = new char[17];
    excludedLast[16] = 'a';
    expect(-1, $noinline$findWithShortLimit(excludedLast, 'a'));
    excludedLast[15] = 'a';
    expect(15, $noinline$findWithShortLimit(excludedLast, 'a'));

    effects = 0;
    expect(2, $noinline$findWithEffects(new byte[] {0, 0, 1, 1}, 1));
    expect(3, effects);
  }
}
