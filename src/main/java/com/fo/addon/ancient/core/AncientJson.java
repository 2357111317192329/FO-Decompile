package com.fo.addon.ancient.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AncientJson {
   private final String s;
   private int i;

   private AncientJson(String s) {
      this.s = s;
   }

   public static Object parse(String text) {
      AncientJson p = new AncientJson(text);
      p.skipWs();
      Object v = p.parseValue();
      p.skipWs();
      return v;
   }

   private char next() {
      if (this.i >= this.s.length()) {
         throw new IllegalArgumentException("JSON 格式错误：意外到达输入末尾（括号可能不配对）");
      } else {
         return this.s.charAt(this.i++);
      }
   }

   private void skipWs() {
      while (this.i < this.s.length()) {
         char c = this.s.charAt(this.i);
         if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
            this.i++;
            continue;
         }
         break;
      }
   }

   private Object parseValue() {
      this.skipWs();
      if (this.i >= this.s.length()) {
         throw new IllegalArgumentException("JSON 格式错误：意外到达输入末尾（括号可能不配对）");
      }

      char c = this.s.charAt(this.i);
      switch (c) {
         case '"':
            return this.parseString();
         case '[':
            return this.parseArray();
         case 'f':
            this.i += 5;
            return Boolean.FALSE;
         case 'n':
            this.i += 4;
            return null;
         case 't':
            this.i += 4;
            return Boolean.TRUE;
         case '{':
            return this.parseObject();
         default:
            return this.parseNumber();
      }
   }

   private Map<String, Object> parseObject() {
      Map<String, Object> map = new LinkedHashMap<>();
      this.i++;
      this.skipWs();
      if (this.s.charAt(this.i) == '}') {
         this.i++;
         return map;
      }

      char c;
      do {
         this.skipWs();
         String key = this.parseString();
         this.skipWs();
         this.i++;
         Object val = this.parseValue();
         map.put(key, val);
         this.skipWs();
         c = this.next();
      } while (c != '}');

      return map;
   }

   private List<Object> parseArray() {
      List<Object> list = new ArrayList<>();
      this.i++;
      this.skipWs();
      if (this.s.charAt(this.i) == ']') {
         this.i++;
         return list;
      }

      char c;
      do {
         list.add(this.parseValue());
         this.skipWs();
         c = this.next();
      } while (c != ']');

      return list;
   }

   private String parseString() {
      StringBuilder sb = new StringBuilder();
      this.i++;

      while (true) {
         char c = this.s.charAt(this.i++);
         if (c == '"') {
            return sb.toString();
         }

         if (c == '\\') {
            char e = this.s.charAt(this.i++);
            switch (e) {
               case 'b':
                  sb.append('\b');
                  break;
               case 'c':
               case 'd':
               case 'e':
               case 'g':
               case 'h':
               case 'i':
               case 'j':
               case 'k':
               case 'l':
               case 'm':
               case 'o':
               case 'p':
               case 'q':
               case 's':
               default:
                  sb.append(e);
                  break;
               case 'f':
                  sb.append('\f');
                  break;
               case 'n':
                  sb.append('\n');
                  break;
               case 'r':
                  sb.append('\r');
                  break;
               case 't':
                  sb.append('\t');
                  break;
               case 'u':
                  sb.append((char)Integer.parseInt(this.s.substring(this.i, this.i + 4), 16));
                  this.i += 4;
            }
         } else {
            sb.append(c);
         }
      }
   }

   private Object parseNumber() {
      int start = this.i;

      while (
         this.i < this.s.length()
            && (
               Character.isDigit(this.s.charAt(this.i))
                  || this.s.charAt(this.i) == '-'
                  || this.s.charAt(this.i) == '+'
                  || this.s.charAt(this.i) == '.'
                  || this.s.charAt(this.i) == 'e'
                  || this.s.charAt(this.i) == 'E'
            )
      ) {
         this.i++;
      }

      String num = this.s.substring(start, this.i);
      return num.indexOf(46) < 0 && num.indexOf(101) < 0 && num.indexOf(69) < 0 ? Long.parseLong(num) : Double.parseDouble(num);
   }
}
