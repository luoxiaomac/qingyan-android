// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.widget.TextView;

/** Static official links only. Never pass a key, endpoint or user text to a browser. */
final class KeyGuide {
    private static final String[] NAMES={"Google AI Studio","DeepSeek 开放平台","OpenAI 开发者平台","腾讯云","豆包语音"};
    private static final String[] URLS={
            "https://aistudio.google.com/apikey","https://platform.deepseek.com/api_keys",
            "https://platform.openai.com/api-keys","https://console.cloud.tencent.com/cam/capi",
            "https://docs.volcengine.com/docs/doubao-voice/console-usage-faq?lang=zh"};
    static TextView link(MainActivity ui){
        TextView help=ui.label("如何获取密钥？",14,ui.accentColor,true);
        help.setGravity(Gravity.CENTER_VERTICAL);
        help.setMinHeight(ui.dp(48));
        return help;
    }
    static void show(MainActivity ui,boolean speech,int index,String endpoint){
        int id=!speech?index:index==0?2:index==1 || index==4?3:4;
        AlertDialog.Builder dialog=new AlertDialog.Builder(ui).setTitle("获取密钥 · "+NAMES[id]);
        if(id<3 && !Cloud.BASES[id].equals(endpoint.trim())){
            ui.showDialog(dialog.setTitle("使用自定义地址")
                    .setMessage("请向这个接口的提供方申请密钥。确认地址可信后再填写，不要把其他平台的密钥交给它。")
                    .setPositiveButton("知道了",null).create());
            return;
        }
        String steps=id==3?"开通腾讯云语音识别，找到账号的数字 AppID，再获取有语音识别权限的 SecretId 和 SecretKey。回到这里分别填入三项。"
                :id==4?"在豆包语音控制台开通识别服务，为同一个项目创建 API Key，再回来粘贴。"
                :"登录"+NAMES[id]+"，选择项目或账号，创建一把 API Key。复制后回到轻言，粘贴到密钥框并保存。";
        ui.showDialog(dialog.setMessage("密钥是服务商发给你的调用凭证，不能填写登录密码。\n\n"+steps+
                "\n\n费用由服务商收取，请先核对计费规则。不要把密钥发给别人。")
                .setNegativeButton("返回",null).setPositiveButton(id==4?"看官方说明":"打开官方平台",(d,w)->{
                    try{ui.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(URLS[id])));}
                    catch(ActivityNotFoundException | SecurityException e){
                        ui.showDialog(new AlertDialog.Builder(ui).setTitle("无法打开浏览器")
                                .setMessage("请用浏览器访问 "+URLS[id]).setPositiveButton("知道了",null).create());
                    }
                }).create());
    }
}
