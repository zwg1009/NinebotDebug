package com.reawork.tftpatcher;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class PowerPeakSelfTest {
    private static int assertions;
    public static void main(String[] args) throws Exception {
        require(hex(PowerPeakProtocol.readRequest()).equals("5aa5003e0170f5"),"exact read");
        require(hex(PowerPeakProtocol.setRequest(PowerPeakProtocol.defaults())).equals("5aa50b3e0170f503003219ff69b400d7ffa5"),"exact settings");
        require(hex(PowerPeakProtocol.clearPeakRequest()).equals("5aa5083e0170f50000000000000000"),"exact clear learning only");
        require(PowerPeakProtocol.defaults().rgb()==0xFFFF69B4,"pink default");
        require(PowerPeakProtocol.defaults().secondRgb()==0xFF00D7FF,"alternate default color");
        require(PowerPeakProtocol.alternatingSecondColor()==0xFF00D7FF,"mode selection alternate color");
        require(PowerPeakProtocol.defaults().strobeHz==4,"default strobe frequency");
        NinebotEncryption2 codec=new NinebotEncryption2("NINEBOT_TEST");codec.establish(new byte[16],new byte[16]);
        List<String> vectors=new ArrayList<>();
        for(boolean enabled:new boolean[]{false,true}) for(int threshold:new int[]{0,1,33,50,99,100})
            for(int mode=0;mode<=PowerPeakProtocol.RAINBOW;mode++)
            for(int[] pair:new int[][]{{-32768,400},{-1,1},{0,0},{0,1},{1,1},{1,3},{1,32767},{2,3},{200,400},{201,400},{399,400},{400,400},{32767,32767}}) {
                int raw=pair[0],peak=pair[1];
                PowerPeakProtocol.Settings settings=new PowerPeakProtocol.Settings(enabled,threshold,mode,255,105,180,18,28,38);
                int flags=9|(peak>0?2:0)|(enabled&&raw>0&&peak>0&&raw*100>threshold*peak?4:0);
                int percent=raw>0&&peak>0?raw*100/peak:0;
                for(long tick:new long[]{0,0x80000000L,0xFFFFFFFFL}) {
                    byte[] reply=reply(settings,flags,raw,peak,percent,tick);
                    require(PowerPeakProtocol.isReply(reply),"valid sampled snapshot");
                    PowerPeakProtocol.Snapshot parsed=PowerPeakProtocol.parseReply(reply);
                    require(parsed.settings.sameSetting(settings)&&parsed.raw==raw&&parsed.peak==peak&&parsed.percent==percent&&parsed.tick==tick,"signed raw/unsigned tick/settings exact");
                    require(parsed.rawValid()&&parsed.peakValid()==(peak>0)&&parsed.sampled()&&parsed.thresholdMet()==((flags&4)!=0),"flags exact");
                    require(parsed.percentValid()==(raw>=0&&peak>0),"percent availability including zero and negative");
                    require(!PowerDiagnosticProtocol.isReply(reply)&&!LightingProtocol.isReply(reply)&&!ThrottleLightingProtocol.isSettingsReply(reply),"F5 isolated");
                    byte[] wire=codec.encryptFrame(2,reply);
                    require(wire.length==34&&codec.decryptFrame(wire).valid&&Arrays.equals(codec.decryptFrame(wire).plain,reply),"actual encrypted ACK");
                    wire[12]^=1;require(!codec.decryptFrame(wire).valid,"MAC tamper rejected");
                    if(tick==0xFFFFFFFFL&&threshold==50) {
                        vectors.add(vector("read",PowerPeakProtocol.readRequest(),reply,settings,flags,raw,peak,percent,tick));
                        vectors.add(vector("set",PowerPeakProtocol.setRequest(settings),reply,settings,flags,raw,peak,percent,tick));
                    }
                }
            }
        for (int hz = 1; hz <= 10; hz++) {
            PowerPeakProtocol.Settings settings = new PowerPeakProtocol.Settings(true, 50,
                    PowerPeakProtocol.STROBE, 255, 105, 180, 0, 215, 255, hz);
            require(LightingProtocol.unpackStrobeHz(PowerPeakProtocol.setRequest(settings)[10] & 255) == hz,
                    "F5 packs frequency " + hz + " Hz");
            PowerPeakProtocol.Snapshot parsed = PowerPeakProtocol.parseReply(
                    reply(settings, 15, 1, 1, 100, 20));
            require(parsed.settings.strobeHz == hz, "F5 frequency round trips " + hz + " Hz");
        }
        for(boolean enabled:new boolean[]{false,true}) {
            PowerPeakProtocol.Settings settings=PowerPeakProtocol.defaults().withEnabled(enabled);
            for(int peak:new int[]{0,400}) {
                int flags=8|(peak>0?2:0);byte[] unavailable=reply(settings,flags,0,peak,0,7);
                require(PowerPeakProtocol.isReply(unavailable),"failed raw read retains learned peak");
                require(!PowerPeakProtocol.parseReply(unavailable).percentValid(),"failed raw read hides percentage");
            }
            byte[] cleared=reply(settings,0,0,0,0,0);
            require(PowerPeakProtocol.isReply(cleared),"clear learning preserves configuration");
            vectors.add(vector("clear",PowerPeakProtocol.clearPeakRequest(),cleared,settings,0,0,0,0,0));
        }
        byte[] valid=reply(new PowerPeakProtocol.Settings(true,50,255,105,180),15,201,400,50,0xFFFFFFFFL);
        PowerPeakProtocol.Snapshot fractional=PowerPeakProtocol.parseReply(valid);
        require(fractional.percent==50&&fractional.thresholdMet(),"exact rational threshold can trigger while displayed floor is 50%");
        for(int pos:new int[]{0,1,2,3,4,5,6,7,27}){byte[] bad=valid.clone();bad[pos]^=1;require(!PowerPeakProtocol.isReply(bad),"reject header marker "+pos);}
        for(int pos:new int[]{8,9,10,17,22}){byte[] bad=valid.clone();bad[pos]=(byte)255;require(!PowerPeakProtocol.isReply(bad),"reject bounds "+pos);}
        for(int flags:new int[]{0,1,2,3,4,7,11}){byte[] bad=valid.clone();bad[17]=(byte)flags;require(!PowerPeakProtocol.isReply(bad),"reject inconsistent flags "+flags);}
        require(!PowerPeakProtocol.isReply(reply(PowerPeakProtocol.defaults(),9,2,1,100,1)),"current positive raw cannot exceed peak");
        require(!PowerPeakProtocol.isReply(reply(PowerPeakProtocol.defaults(),11,1,32768,0,1)),"peak must fit positive signed source");
        require(!PowerPeakProtocol.isReply(reply(PowerPeakProtocol.defaults(),8,1,0,0,1)),"unread raw must be zero");
        require(!PowerPeakProtocol.isReply(reply(PowerPeakProtocol.defaults(),0,0,0,0,1)),"cleared unsampled tick must be zero");
        for(int length:new int[]{0,7,23,27,29})require(!PowerPeakProtocol.isReply(Arrays.copyOf(valid,length)),"reject lengths");
        require(!PowerPeakProtocol.isReply(null),"reject null");
        requireThrows(()->new PowerPeakProtocol.Settings(false,-1,0,0,0),"negative threshold");
        requireThrows(()->new PowerPeakProtocol.Settings(false,101,0,0,0),"high threshold");
        requireThrows(()->new PowerPeakProtocol.Settings(false,50,-1,0,0),"negative RGB");
        requireThrows(()->new PowerPeakProtocol.Settings(false,50,256,0,0),"high RGB");
        requireThrows(()->new PowerPeakProtocol.Settings(false,50,5,0,0,0,0,0,0),"unknown mode");
        requireThrows(()->new PowerPeakProtocol.Settings(false,50,0,0,0,0,0,0,0,0),"frequency below range");
        requireThrows(()->new PowerPeakProtocol.Settings(false,50,0,0,0,0,0,0,0,11),"frequency above range");
        byte[] invalidMode=valid.clone();invalidMode[10]=5;
        require(!PowerPeakProtocol.isReply(invalidMode),"reject unknown mode 5");
        requireThrows(()->PowerPeakProtocol.setRequest(null),"null settings");
        for(byte[] request:new byte[][]{PowerPeakProtocol.readRequest(),PowerPeakProtocol.setRequest(PowerPeakProtocol.defaults()),PowerPeakProtocol.clearPeakRequest()}) {
            byte[] wire=codec.encryptFrame(2,request);require(wire.length==request.length+6&&Arrays.equals(codec.decryptFrame(wire).plain,request),"actual encrypted request");
        }
        byte[] wire=codec.encryptFrame(2,valid);
        for(int cut=1;cut<wire.length;cut++) {
            EncryptedNotificationBuffer buffer=new EncryptedNotificationBuffer();require(buffer.append(Arrays.copyOf(wire,cut)).isEmpty(),"fragment waits");
            List<byte[]> joined=buffer.append(Arrays.copyOfRange(wire,cut,wire.length));require(joined.size()==1&&Arrays.equals(joined.get(0),wire),"fragment joins");
            require(PowerPeakProtocol.parseReply(codec.decryptFrame(joined.get(0)).plain).thresholdMet(),"fragment decrypts and parses actual F5");
        }
        if(args.length>0)Files.write(Path.of(args[0]),("{\"protocol\":\"F5\",\"vectors\":["+String.join(",",vectors)+"]}\n").getBytes(StandardCharsets.UTF_8));
        System.out.println("PowerPeakSelfTest PASS ("+assertions+" assertions, "+vectors.size()+" firmware vectors)");
    }
    private static String vector(String kind,byte[] request,byte[] reply,PowerPeakProtocol.Settings s,int flags,int raw,int peak,int percent,long tick) {
        return "{\"kind\":\""+kind+"\",\"request_hex\":\""+hex(request)+"\",\"reply_hex\":\""+hex(reply)+"\",\"enabled\":"+s.enabled+",\"threshold\":"+s.thresholdPercent+",\"mode\":"+s.mode+",\"strobe_hz\":"+s.strobeHz+",\"red\":"+s.red+",\"green\":"+s.green+",\"blue\":"+s.blue+",\"second_red\":"+s.secondRed+",\"second_green\":"+s.secondGreen+",\"second_blue\":"+s.secondBlue+",\"flags\":"+flags+",\"raw\":"+raw+",\"peak\":"+peak+",\"percent\":"+percent+",\"tick\":"+tick+"}";
    }
    private static byte[] reply(PowerPeakProtocol.Settings s,int flags,int raw,int peak,int percent,long tick){byte[] f=new byte[28];byte[] h={0x5A,(byte)0xA5,21,1,0x3E,0x71,(byte)0xF5,(byte)PowerPeakProtocol.VERSION};System.arraycopy(h,0,f,0,8);f[8]=(byte)(s.enabled?1:0);f[9]=(byte)s.thresholdPercent;f[10]=(byte)LightingProtocol.packMode(s.mode,s.strobeHz);f[11]=(byte)s.red;f[12]=(byte)s.green;f[13]=(byte)s.blue;f[14]=(byte)s.secondRed;f[15]=(byte)s.secondGreen;f[16]=(byte)s.secondBlue;f[17]=(byte)flags;put16(f,18,raw);put16(f,20,peak);f[22]=(byte)percent;for(int i=0;i<4;i++)f[23+i]=(byte)(tick>>>(i*8));f[27]=(byte)0xA5;return f;}
    private static void put16(byte[] out,int pos,int value){out[pos]=(byte)value;out[pos+1]=(byte)(value>>>8);}
    private static String hex(byte[] value){StringBuilder b=new StringBuilder();for(byte x:value)b.append(String.format("%02x",x&255));return b.toString();}
    private static void require(boolean value,String label){assertions++;if(!value)throw new AssertionError(label);}
    private static void requireThrows(Runnable action,String label){try{action.run();throw new AssertionError(label);}catch(IllegalArgumentException expected){assertions++;}}
}
