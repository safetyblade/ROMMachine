package com.swordfish.lemuroid.app.mobile.feature.cartvault;
import java.nio.file.*;
import java.util.*;
class Xdelta {
 boolean running=true;
 boolean progress(long n){return running;}
 native boolean apply(String source,String patch,String output,long max);
 public static void main(String[] args)throws Exception{
  System.load(args[0]);
  Xdelta decoder=new Xdelta();
  byte[] v=HexFormat.of().parseHex("d6c3c400000103000a03000103015a13020200");
  Files.writeString(Path.of("base"),"ABC");
  Files.write(Path.of("delta"),v);
  if(!decoder.apply("base","delta","out1",3)||!Files.readString(Path.of("out1")).equals("ABZ")) throw new AssertionError("SOURCE");
  if(decoder.apply("base","delta","out2",2)) throw new AssertionError("limit");
  decoder.running=false;
  if(decoder.apply("base","delta","out3",3))throw new AssertionError("cancel");
  decoder.running=true;
  Files.write(Path.of("delta"),Arrays.copyOf(v,v.length-1));
  if(decoder.apply("base","delta","out4",3))throw new AssertionError("truncated");
  Files.write(Path.of("delta"),HexFormat.of().parseHex("d6c3c40001020043a000013a0300a000fd377a585a000000ff12d9410200210116000000742fe5a3e00fff00195d0020effbbffea3b15ee5f83fb2aa2655f868704170150e2418cf01a000"));
  if(!decoder.apply("base","delta","out5",4096)||!Files.readString(Path.of("out5")).equals("A".repeat(4096))) throw new AssertionError("LZMA");
  System.out.println("VCDIFF source block, output cap, cancellation, truncation and LZMA PASS");
 }
}
