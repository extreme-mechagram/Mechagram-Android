import org.telegram.messenger.GramAmount;
public class GramAmountTest {
 static void equal(String expected,String actual){if(!expected.equals(actual))throw new AssertionError(actual);}
 static void invalid(String value){try{GramAmount.canonical(value);throw new AssertionError("Accepted "+value);}catch(IllegalArgumentException expected){}}
 public static void main(String[] args){
  equal("0.000000001",GramAmount.canonical("0,000000001"));
  equal("0.4",GramAmount.canonical("0.400000000"));
  equal("10.5",GramAmount.canonical(" 10,500 "));
  equal("9223372036.854775807",GramAmount.canonical("9223372036.854775807"));
  for(String s:new String[]{"0","-1","NaN","Infinity","1e9","1.0000000001","9223372036.854775808","/start","1\n/gram 2 3","99999999999999999999999999999999"})invalid(s);
  equal("@User_1",GramAmount.recipient("User_1"));equal("123",GramAmount.recipient("123"));
  for(String s:new String[]{"a b","@a\n/start","bad/name","","9223372036854775808"}){
   try{GramAmount.recipient(s);throw new AssertionError("Accepted recipient "+s);}catch(IllegalArgumentException expected){}
  }
  System.out.println("GRAM precision, limits and recipient validation passed");
 }
}
