package com.fo.addon.ancient.core;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

public final class AncientNbt {
   private final byte[] data;
   private int pos;

   private AncientNbt(byte[] data) {
      this.data = data;
   }

   public static Object read(byte[] raw) {
      byte[] d = raw;
      if (raw.length >= 2 && (raw[0] & 255) == 31 && (raw[1] & 255) == 139) {
         try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(raw))) {
            d = in.readAllBytes();
         } catch (IOException e) {
            throw new IllegalStateException("NBT gzip 解压失败", e);
         }
      }

      AncientNbt nbt = new AncientNbt(d);
      int type = nbt.readByte();
      nbt.readString();
      return nbt.readPayload(type);
   }

   private int readByte() {
      return this.data[this.pos++];
   }

   private int readUnsignedByte() {
      return this.data[this.pos++] & 0xFF;
   }

   private short readShort() {
      short v = (short)((this.data[this.pos] & 255) << 8 | this.data[this.pos + 1] & 0xFF);
      this.pos += 2;
      return v;
   }

   private int readInt() {
      int v = (this.data[this.pos] & 255) << 24 | (this.data[this.pos + 1] & 255) << 16 | (this.data[this.pos + 2] & 255) << 8 | this.data[this.pos + 3] & 255;
      this.pos += 4;
      return v;
   }

   private long readLong() {
      long v = 0L;

      for (int i = 0; i < 8; i++) {
         v = v << 8 | this.data[this.pos + i] & 0xFF;
      }

      this.pos += 8;
      return v;
   }

   private String readString() {
      int len = (this.data[this.pos] & 255) << 8 | this.data[this.pos + 1] & 255;
      this.pos += 2;
      String s = new String(this.data, this.pos, len, StandardCharsets.UTF_8);
      this.pos += len;
      return s;
   }

   private Object readPayload(int type) {
      switch (type) {
         case 1:
            return (byte)this.readByte();
         case 2:
            return this.readShort();
         case 3:
            return this.readInt();
         case 4:
            return this.readLong();
         case 5:
            return Float.intBitsToFloat(this.readInt());
         case 6:
            return Double.longBitsToDouble(this.readLong());
         case 7: {
            int len = this.readInt();
            byte[] a = new byte[len];
            System.arraycopy(this.data, this.pos, a, 0, len);
            this.pos += len;
            return a;
         }
         case 8:
            return this.readString();
         case 9: {
            int elemType = this.readUnsignedByte();
            int len = this.readInt();
            List<Object> list = new ArrayList<>(Math.max(len, 0));
            if (elemType != 0 && len > 0) {
               for (int i = 0; i < len; i++) {
                  list.add(this.readPayload(elemType));
               }

               return list;
            } else {
               return list;
            }
         }
         case 10:
            Map<String, Object> map = new LinkedHashMap<>();

            while (true) {
               int t = this.readUnsignedByte();
               if (t == 0) {
                  return map;
               }

               String name = this.readString();
               map.put(name, this.readPayload(t));
            }
         case 11: {
            int len = this.readInt();
            int[] a = new int[len];

            for (int i = 0; i < len; i++) {
               a[i] = this.readInt();
            }

            return a;
         }
         case 12: {
            int len = this.readInt();
            long[] a = new long[len];

            for (int i = 0; i < len; i++) {
               a[i] = this.readLong();
            }

            return a;
         }
         default:
            throw new IllegalStateException("未知 NBT 类型: " + type);
      }
   }
}
