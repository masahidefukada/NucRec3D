package sl3dfusion;
import java.nio.file.*;import javax.script.*;
/** Compile all shipped JS and invoke the replay through the same Fiji script entry point. */
public final class SL3D261ScriptCheck {
 public static void main(String[] args)throws Exception{
  ScriptEngine e=new ScriptEngineManager().getEngineByName("nashorn");if(e==null)throw new IllegalStateException("Fiji JavaScript engine missing");for(int i=0;i<args.length-2;i++){String s=new String(Files.readAllBytes(Paths.get(args[i])),"UTF-8");((Compilable)e).compile(s);System.out.println("COMPILED "+args[i]);}String js=new String(Files.readAllBytes(Paths.get(args[args.length-3])),"UTF-8");e.eval(js);Invocable in=(Invocable)e;Object result=in.invokeFunction("sl3d261Check",args[args.length-2],"Replay",args[args.length-1]);System.out.println(result);
 }
}
