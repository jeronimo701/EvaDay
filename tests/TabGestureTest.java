package ru.nanospora.evaday;
public final class TabGestureTest {
 static int count=0;
 static void check(boolean b){if(!b)throw new AssertionError("case "+count);count++;}
 public static void main(String[] args){
  if(TabGesture.other(0)!=1||TabGesture.other(1)!=0||TabGesture.other(2)!=0)throw new AssertionError("return rail");
  check(TabGesture.classify(0,-29,3,false)==TabGesture.HORIZONTAL);
  check(TabGesture.classify(1,29,3,false)==TabGesture.HORIZONTAL);
  check(TabGesture.classify(0,29,3,false)==TabGesture.REJECT);
  check(TabGesture.classify(1,-29,3,false)==TabGesture.REJECT);
  check(TabGesture.classify(1,4,-35,false)==TabGesture.REJECT);
  check(TabGesture.classify(1,4,-35,true)==TabGesture.SIDE_UP);
  check(TabGesture.classify(1,4,35,true)==TabGesture.REJECT);
  check(TabGesture.complete(TabGesture.SIDE_UP,1,7,-112,421));
  check(!TabGesture.complete(TabGesture.SIDE_UP,1,75,-112,421));
  check(!TabGesture.complete(TabGesture.HORIZONTAL,0,-80,70,421));
  check(TabGesture.complete(TabGesture.HORIZONTAL,0,-80,12,421));
  check(TabGesture.complete(TabGesture.HORIZONTAL,1,80,12,421));
  check(!TabGesture.complete(TabGesture.HORIZONTAL,0,-80,12,1400));
  check(!TabGesture.complete(TabGesture.HORIZONTAL,1,80,12,-1));
  check(TabGesture.flipDirection(1,true)==-1);
  check(TabGesture.flipDirection(1,false)==1);
  check(TabGesture.flipDirection(0,true)==1);
  check(TabGesture.flipDirection(0,false)==-1);
  System.out.println("PASS "+count+" gesture and direction checks");
 }
}
