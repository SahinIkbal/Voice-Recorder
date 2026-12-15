import org.fossify.voicerecorder.helpers.Naming;
import org.fossify.voicerecorder.recorder.WavRecorderKt;
import java.util.*;
import java.nio.*;
class Check {
 static void verify(String got,String expected) {
   if (!got.equals(expected)) throw new AssertionError(got+" != "+expected);
   System.out.println(got);
 }
 public static void main(String[] args) {
   TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
   Naming n=new Naming("Meetings","Client: A/B",7,new Date(0));
   verify(n.render("{profile}_{date}_{time}_{counter}",0),"Meetings_1970-01-01_000000_0007");
   verify(n.render("{title}_{device}_{duration}",125),"Client_ A_B_Test_Phone_2m5s");
   verify(n.render("%Y%M%D_%h%m%s",1),"19700101_000000");
   verify(n.render("{year}-{month}-{day}",1),"1970-January-Thursday");
   verify(n.render("..",1),"Recording");
   verify(new Naming("Music","",12345,new Date(0)).render("{title}_{counter}",1),"Music_12345");
   verify(n.render("{{title}}_{unknown}_%Y_{",0),"{Client_ A_B}_{unknown}_1970_{");
   verify(new Naming("100%","{date} $1 %Y",1,new Date(0)).render("{profile}_{title}",0),"100%_{date} $1 %Y");
   verify(n.render("{date}{time}{counter}%s",0),"1970-01-01000000000700");
   verify(n.render("} { } %",0),"} { } %");
   ByteBuffer b=ByteBuffer.wrap(WavRecorderKt.wavHeader(96000)).order(ByteOrder.LITTLE_ENDIAN);
   if (b.capacity()!=44 || b.getInt(4)!=96036 || b.getInt(24)!=48000 || b.getInt(40)!=96000 || b.getShort(34)!=16) throw new AssertionError();
   System.out.println("WAV header OK");
 }
}
