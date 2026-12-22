// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

// Synthetic edge evidence, independent of screen geometry. Compare to the
// engine's own clean result, counting target-text accuracy separately.
final class PairReplay {
    private static char neighbor(char key) {
        for(String row:new String[]{"23","456","789","qwertyuiop","asdfghjkl","zxcvbnm"}) {
            int i=row.indexOf(key);
            if(i>=0) return row.charAt(i+1<row.length()?i+1:i-1);
        }
        throw new IllegalArgumentException("not a key");
    }
    private static String[] predict(Session s,boolean nine,String code,String hints,int at) {
        int[] dt=new int[code.length()];
        Arrays.fill(dt,135);
        if(at>=0) dt[at+1]=65;
        String[] items=s.suggest(nine,code,null);
        Session.Request q=s.request();
        String[] alt=code.length()<=16?s.alternative(code,hints,false):null;
        if(alt==null) alt=s.repairSentence(nine,code,hints,dt);
        if(alt==null && code.length()>=7) alt=Revision.tailRepair(s,nine,code,hints,items);
        if(q!=null) {
            items=s.rank(q);
            s.rankRepair(q,alt);
            if(q.corrected!=null) alt=q.corrected;
        }
        return RepairPolicy.merge(nine,code,hints,items,alt,q==null?0:q.margin);
    }
    public static void main(String[] args) throws Exception {
        Mixed.load(new FileInputStream("data/en_mixed.tsv"));
        try(Session s=new Session("build/ink.qyd",args.length>0?args[0]:null)) {
            if(!s.ready()) throw new IllegalStateException("dictionary or model unavailable");
            for(boolean nine:new boolean[]{false,true}) {
                int total=0,hit=0,second=0,changed=0,clean=0,count=0;
                for(String suite:new String[]{"chat60","chat40"})
                for(String line:Files.readAllLines(Path.of("tests/device/"+suite+".txt"))) {
                    String[] row=line.split(" ");
                    String code=Revision.code(nine,row[1]);
                    int n=code.length();
                    String[] direct=predict(s,nine,code,new String(new char[n]),-1);
                    count++;
                    if(direct.length==0) continue;
                    String ref=direct[0];
                    if(ref.equals(row[2])) clean++;
                    if(n<4 || n>24) continue;
                    for(int i=0;i<n-1;i++) {
                        char[] typed=code.toCharArray(),hints=new char[n];
                        for(int k=1;k<n;k+=5) hints[k]=neighbor(typed[k]);
                        for(int k=i;k<=i+1;k++) {
                            hints[k]=typed[k];
                            typed[k]=neighbor(typed[k]);
                        }
                        String[] fixed=predict(s,nine,new String(typed),new String(hints),i);
                        total++;
                        boolean first=fixed.length>0 && ref.equals(fixed[0]);
                        if(first) hit++;
                        if(first || (fixed.length>=4 && ref.equals(fixed[2]))) second++;
                        hints[i]=typed[i]; hints[i+1]=typed[i+1];
                        String[] edge=predict(s,nine,code,new String(hints),i);
                        if(edge.length==0 || !ref.equals(edge[0])) changed++;
                    }
                }
                System.out.printf("%d clean=%d/%d pairs=%d recovered=%d top2=%d falseChanges=%d%n",
                        nine?9:26,clean,count,total,hit,second,changed);
            }
        }
    }
}
