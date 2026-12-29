/*
 * Copyright (C) 2025 The Android Open Source Project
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
  /// CHECK-START: void Main.$noinline$clamp(int[], int, int) loop_optimization (before)
  /// CHECK-DAG: Min loop:<<Loop:B\d+>>
  /// CHECK-DAG: Max loop:<<Loop>>
  //
  /// CHECK-START-ARM64: void Main.$noinline$clamp(int[], int, int) loop_optimization (after)
  /// CHECK-IF: hasIsaFeature("sve")
  ///   CHECK-NOT: Vec{{Min|Max}}
  /// CHECK-ELSE:
  ///   CHECK-DAG: VecLoad loop:<<Loop:B\d+>>
  ///   CHECK-DAG: VecMin loop:<<Loop>>
  ///   CHECK-DAG: <<Max:d\d+>> VecMax loop:<<Loop>>
  ///   CHECK-DAG: VecStore [{{l\d+,i\d+}},<<Max>>] loop:<<Loop>>
  /// CHECK-FI:
  //
  /// CHECK-START-ARM64: void Main.$noinline$clamp(int[], int, int) disassembly (after)
  /// CHECK-IF: not hasIsaFeature("sve")
  ///   CHECK-DAG: smin {{v\d+}}.4s,
  ///   CHECK-DAG: smax {{v\d+}}.4s,
  /// CHECK-FI:
  private static void $noinline$clamp(int[] values, int lower, int upper) {
    for (int i = 0; i < values.length; i++) {
      int x = values[i];
      int capped = x < upper ? x : upper;
      values[i] = lower > capped ? lower : capped;
    }
  }

  /// CHECK-START: void Main.$noinline$minThenNarrow(short[], short[], int) loop_optimization (before)
  /// CHECK: Min loop:{{B\d+}}
  //
  /// CHECK-START: void Main.$noinline$minThenNarrow(short[], short[], int) loop_optimization (after)
  /// CHECK-NOT: VecMin
  private static void $noinline$minThenNarrow(short[] dst, short[] src, int upper) {
    int length = Math.min(dst.length, src.length);
    for (int i = 0; i < length; i++) {
      int x = src[i];
      dst[i] = (short) (x < upper ? x : upper);
    }
  }

  public static void main(String[] args) {
    int[] input = {Integer.MIN_VALUE, -11, -10, -1, 0, 1, 10, 11, Integer.MAX_VALUE};
    // Exercise zero trips, incomplete vectors, full vectors and a scalar tail.
    int[][] boundPairs = {{-10, 10}, {10, -10}, {Integer.MIN_VALUE, Integer.MAX_VALUE}};
    for (int size : new int[] {0, 1, 3, 4, 5, 16, 17, 129}) {
      for (int[] bounds : boundPairs) {
        int[] values = new int[size];
        for (int i = 0; i < size; i++) {
          values[i] = input[i % input.length];
        }
        $noinline$clamp(values, bounds[0], bounds[1]);
        for (int i = 0; i < size; i++) {
          int expected = Math.max(bounds[0], Math.min(input[i % input.length], bounds[1]));
          if (values[i] != expected) {
            throw new AssertionError("clamp at " + i + ": " + values[i] + " != " + expected);
          }
        }
      }
    }

    short[] src = new short[17];
    short[] dst = new short[src.length];
    for (int i = 0; i < src.length; i++) {
      src[i] = (short) (i % 2 == 0 ? Short.MIN_VALUE : Short.MAX_VALUE);
    }
    // The int bound compares greater than every short but would narrow to -1.
    $noinline$minThenNarrow(dst, src, 65535);
    for (int i = 0; i < dst.length; i++) {
      if (dst[i] != src[i]) {
        throw new AssertionError("narrow at " + i + ": " + dst[i] + " != " + src[i]);
      }
    }
  }
}
