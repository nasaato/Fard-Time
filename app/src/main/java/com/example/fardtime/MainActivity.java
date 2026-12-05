package com.example.fardtime;

import android.Manifest;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import com.batoulapps.adhan.CalculationMethod;
import com.batoulapps.adhan.CalculationParameters;
import com.batoulapps.adhan.Coordinates;
import com.batoulapps.adhan.data.DateComponents;
import com.batoulapps.adhan.Madhab;
import com.batoulapps.adhan.Prayer;
import com.batoulapps.adhan.PrayerTimes;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private static final String[] CITIES = {"Бишкек","Ош","Каракол","Нарын","Талас","Баткен","Балыкчы","Чолпон-Ата","Токмок","Кара-Балта"};
    private static final int[] IDS = {1,2,7,30,5,57,6,8,22,25};
    private static final double[][] COORDS = {{42.8746,74.5698},{40.5139,72.8161},{42.4907,78.3936},{41.4287,75.9911},{42.5228,72.2264},{40.0626,70.8194},{42.4602,76.1871},{42.6494,77.0823},{42.8419,75.3015},{42.8142,73.8481}};
    private static final String[] NAMES = {"Фаджр","Зухр","Аср","Магриб","Иша"};
    private static final String[] KEYS = {"fajr","sunrise","dhuhr","asr","maghrib","isha"};
    private static final Prayer[] PRAYERS = {Prayer.FAJR,Prayer.DHUHR,Prayer.ASR,Prayer.MAGHRIB,Prayer.ISHA};
    private int city, madhab;
    private TextView dateView, currentView, syncView;
    private Button cityButton;
    private LinearLayout list;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private android.content.SharedPreferences prefs() { return getSharedPreferences("settings", MODE_PRIVATE); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state); WindowCompat.enableEdgeToEdge(getWindow()); setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main),(v,insets)->{
            Insets b=insets.getInsets(WindowInsetsCompat.Type.systemBars()); v.setPadding(b.left+24,b.top+16,b.right+24,b.bottom+16); return insets;
        });
        city=prefs().getInt("city",0); madhab=prefs().getInt("madhab",0);
        dateView=findViewById(R.id.todayDate); currentView=findViewById(R.id.currentPrayer); cityButton=findViewById(R.id.location);
        list=findViewById(R.id.prayerList); syncView=findViewById(R.id.syncStatus);
        Spinner spinner=findViewById(R.id.madhabSpinner);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new String[]{"Шафиитский мазхаб","Ханафитский мазхаб"});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); spinner.setAdapter(adapter); spinner.setSelection(madhab);
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int pos,long id){madhab=pos;prefs().edit().putInt("madhab",pos).apply();refresh();}
            @Override public void onNothingSelected(android.widget.AdapterView<?> p){}
        });
        cityButton.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Выберите город Кыргызстана").setItems(CITIES,(d,w)->{city=w;prefs().edit().putInt("city",w).apply();refresh();}).show());
        refresh();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            ActivityCompat.requestPermissions(this,new String[]{Manifest.permission.POST_NOTIFICATIONS},101);
    }

    private PrayerTimes calculate(Calendar day){
        CalculationParameters p=CalculationMethod.MUSLIM_WORLD_LEAGUE.getParameters(); p.madhab=madhab==1?Madhab.HANAFI:Madhab.SHAFI;
        return new PrayerTimes(new Coordinates(COORDS[city][0],COORDS[city][1]),DateComponents.from(day.getTime()),p);
    }
    private String cacheKey(){return "official_"+IDS[city]+"_"+new SimpleDateFormat("yyyyMMdd",Locale.US).format(new Date());}
    private void refresh(){
        if(dateView==null)return;
        cityButton.setText(CITIES[city]+" ⌄"); dateView.setText(DateFormat.getDateInstance(DateFormat.FULL,new Locale("ru")).format(new Date()));
        Date[] cached=readCache(cacheKey()); render(cached);
        syncView.setText(cached==null?"Расчёт по координатам · синхронизация с Муфтиятом…":"Время Муфтията · сохранено на устройстве");
        final int selected=city; final String key=cacheKey();
        executor.execute(()->{
            Date[] times=fetch(selected); if(times==null)return;
            StringBuilder raw=new StringBuilder(); for(Date d:times)raw.append(new SimpleDateFormat("HH:mm",Locale.US).format(d)).append(",");
            prefs().edit().putString(key,raw.toString()).apply();
            runOnUiThread(()->{if(city==selected){render(times);syncView.setText("Обновлено по календарю Муфтията · сохранено");}});
        });
    }
    private Date[] readCache(String key){
        String raw=prefs().getString(key,null); if(raw==null)return null;
        try{String[] a=raw.split(",");if(a.length<6)return null;Date[] out=new Date[6];Calendar c=Calendar.getInstance();
            for(int i=0;i<6;i++){String[] hm=a[i].split(":");c.set(Calendar.HOUR_OF_DAY,Integer.parseInt(hm[0]));c.set(Calendar.MINUTE,Integer.parseInt(hm[1]));c.set(Calendar.SECOND,0);c.set(Calendar.MILLISECOND,0);out[i]=c.getTime();}return out;
        }catch(Exception e){return null;}
    }
    private String readResponse(java.io.InputStream input) throws java.io.IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096]; int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toString("UTF-8");
    }

    private Date[] fetch(int index){
        HttpURLConnection c=null;
        try{
            String day=new SimpleDateFormat("dd-MM-yyyy",Locale.US).format(new Date());
            c=(HttpURLConnection)new URL("https://muftiyat.kg/ru/api/v1/calendar/"+IDS[index]+"/?start="+day+"&end="+day).openConnection();
            c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setRequestProperty("Accept","application/json");
            Object root=new org.json.JSONTokener(readResponse(c.getInputStream())).nextValue();
            JSONArray rows=root instanceof JSONArray?(JSONArray)root:findRows((JSONObject)root); JSONObject row=rows.getJSONObject(0);
            Date[] result=new Date[6];Calendar cal=Calendar.getInstance();
            for(int i=0;i<6;i++){String[] hm=row.getString(KEYS[i]).split(":");cal.set(Calendar.HOUR_OF_DAY,Integer.parseInt(hm[0]));cal.set(Calendar.MINUTE,Integer.parseInt(hm[1]));cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);result[i]=cal.getTime();}return result;
        }catch(Exception e){return null;}finally{if(c!=null)c.disconnect();}
    }
    private JSONArray findRows(JSONObject obj)throws Exception{
        for(String k:new String[]{"results","data","calendar","times","prayertimes"})if(obj.has(k))return obj.getJSONArray(k);
        JSONArray a=new JSONArray();a.put(obj);return a;
    }
    private void render(Date[] official){
        PrayerTimes computed=calculate(Calendar.getInstance()); Date[] times=new Date[5];
        Date sunrise=official==null?computed.timeForPrayer(Prayer.SUNRISE):official[1];
        if(official==null){for(int i=0;i<5;i++)times[i]=computed.timeForPrayer(PRAYERS[i]);}
        else {int[] col={0,2,3,4,5};for(int i=0;i<5;i++)times[i]=official[col[i]];}
        Date now=new Date();int next=-1;for(int i=0;i<5;i++)if(next<0&&times[i].after(now))next=i;
        list.removeAllViews(); addRow("Восход",sunrise,false,null);
        for(int i=0;i<5;i++){final int n=i;CheckBox cb=new CheckBox(this);cb.setText("Напомнить");cb.setTextSize(12);
            cb.setChecked(prefs().getBoolean("alarm_"+i,false));
            cb.setOnCheckedChangeListener((b,checked)->{prefs().edit().putBoolean("alarm_"+n,checked).apply();setAlarm(n,checked,times[n]);});
            addRow(NAMES[i],times[i],i==next,cb);
        }
        currentView.setText(next>=0?"Следующий намаз: "+NAMES[next]+"\n"+format(times[next]):"Все намазы на сегодня завершены");
    }
    private void addRow(String name,Date time,boolean selected,CheckBox alarm){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(12,8,8,8);row.setBackgroundColor(selected?0xFFE1EEE5:0xFFFFFFFF);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.bottomMargin=6;row.setLayoutParams(rp);
        TextView label=new TextView(this);label.setText(name);label.setTextColor(0xFF163D2D);label.setTextSize(16);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        TextView timeView=new TextView(this);timeView.setText(format(time));timeView.setTextColor(0xFF163D2D);timeView.setTextSize(16);timeView.setTypeface(null,android.graphics.Typeface.BOLD);row.addView(timeView);
        if(alarm!=null)row.addView(alarm);list.addView(row);
    }
    private void setAlarm(int index,boolean enabled,Date time){
        AlarmManager manager=(AlarmManager)getSystemService(ALARM_SERVICE);
        Intent i=new Intent(this,PrayerAlarmReceiver.class).putExtra("prayerName",NAMES[index]).putExtra("prayerIndex",index);
        PendingIntent pi=PendingIntent.getBroadcast(this,index,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        if(!enabled){manager.cancel(pi);return;}
        if(Build.VERSION.SDK_INT>=31&&!manager.canScheduleExactAlarms()){
            prefs().edit().putBoolean("alarm_"+index,false).apply();
            new AlertDialog.Builder(this).setTitle("Разрешите точные будильники").setMessage("Чтобы напоминание сработало вовремя, разрешите точные будильники.")
                .setPositiveButton("Настройки",(d,w)->startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())))).setNegativeButton("Отмена",null).show();refresh();return;
        }
        long at=time.getTime();if(at<=System.currentTimeMillis())at+=AlarmManager.INTERVAL_DAY;
        manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);
    }
    private String format(Date d){return new SimpleDateFormat("HH:mm",Locale.getDefault()).format(d);}
    @Override protected void onDestroy(){super.onDestroy();executor.shutdown();}
}