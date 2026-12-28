package local.filehub.android;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.RecyclerView;
import java.util.*;

/** Cover-first shelf with a real reading continuation and controls scoped to the current shelf. */
final class BookshelfAdapter extends RecyclerView.Adapter<BookshelfAdapter.Holder> {
    interface Host {
        String title(); String filter(); int columns(); int paneWidth();
        String name(FileItem item); String detail(FileItem item); String status(FileItem item);
        boolean collection(FileItem item); boolean selected(FileItem item); boolean selecting(); void select(FileItem item);
        BookProgressStore.Entry progress(FileItem item); BookProgressStore.Entry continuation();
        void open(FileItem item); void actions(FileItem item); void filter(String value); void sort(); void density();
        void cover(FileItem item,ImageView target); void cancel(ImageView target);
    }
    final Context context;final Host host;
    final List<FileItem> items=new ArrayList<>();
    final int paper,ink,muted,accent;
    BookshelfAdapter(Context context,Host host){
        this.context=context;this.host=host;
        boolean dark=Ui.dark(context);paper=dark?0xff171b20:0xfff6f3ed;ink=dark?0xffeee8dc:0xff292c31;muted=dark?0xffa7a8ab:0xff66635e;accent=dark?0xffc9b38f:0xff756044;
    }
    void submit(List<FileItem> source){
        int oldCount=getItemCount();items.clear();items.addAll(source);int nextCount=getItemCount();
        int common=Math.min(oldCount,nextCount);if(common>0)notifyItemRangeChanged(0,common);
        if(nextCount>oldCount)notifyItemRangeInserted(oldCount,nextCount-oldCount);
        else if(oldCount>nextCount)notifyItemRangeRemoved(nextCount,oldCount-nextCount);
    }
    boolean fullSpan(int position){return position==0||position<=items.size()&&virtual(items.get(position-1));}
    private boolean virtual(FileItem item){return item.path.startsWith("action://");}
    @Override public int getItemCount(){return items.size()+1;}
    @Override public int getItemViewType(int position){return position==0?0:virtual(items.get(position-1))?2:1;}
    static final class Holder extends RecyclerView.ViewHolder {
        final LinearLayout root;ImageView cover;FileItem bound;
        Holder(LinearLayout root){super(root);this.root=root;}
    }
    @Override public Holder onCreateViewHolder(ViewGroup parent,int type){
        LinearLayout root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        return new Holder(root);
    }
    @Override public void onBindViewHolder(Holder holder,int position){
        if(holder.cover!=null)host.cancel(holder.cover);
        holder.cover=null;holder.bound=null;LinearLayout root=holder.root;root.removeAllViews();root.setOnClickListener(null);root.setOnLongClickListener(null);root.setClickable(false);root.setLongClickable(false);root.setFocusable(false);root.setContentDescription(null);
        root.setPadding(dp(8),dp(10),dp(8),dp(18));root.setBackgroundColor(paper);
        if(position==0){header(holder);return;}
        FileItem item=items.get(position-1);
        if(virtual(item)){empty(root,item);return;}
        card(holder,item);
    }
    private void header(Holder holder){
        LinearLayout root=holder.root;root.setPadding(dp(16),dp(4),dp(16),dp(4));
        TextView eyebrow=text("本棚",10,muted,true);eyebrow.setLetterSpacing(.16f);root.addView(eyebrow);
        LinearLayout titleRow=row();TextView title=text(host.title(),29,ink,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(title,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));
        Button density=button(host.columns()==2?"▦":"▥",host.columns()==2?"表紙を小さく表示":"表紙を大きく表示",host::density);
        density.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,23); // Icon glyph, like the adjacent 48dp icon buttons.
        if(host.columns()<=3)titleRow.addView(density,new LinearLayout.LayoutParams(dp(48),dp(48)));
        root.addView(titleRow);
        String[] values={"all","reading","unread","complete"},labels={"すべて","読書中","未読","読了"};
        Button[] choices=new Button[values.length];
        int needed=0;
        for(int i=0;i<values.length;i++){
            String value=values[i];boolean active=value.equals(host.filter());Button chip=button(labels[i],labels[i]+(active?"、選択中":""),()->host.filter(value));
            chip.setTextColor(active?paper:muted);chip.setBackground(round(active?ink:Color.TRANSPARENT,22));chip.setSelected(active);
            chip.setSingleLine(true);chip.setMinWidth(dp(66));chip.setPadding(dp(12),0,dp(12),0);
            chip.measure(View.MeasureSpec.UNSPECIFIED,View.MeasureSpec.UNSPECIFIED);
            choices[i]=chip;needed+=chip.getMeasuredWidth()+dp(4);
        }
        // Measure the actual labels so all four filters stay visible with nonlinear font scaling.
        int across=needed<=host.paneWidth()-dp(32)?4:2;
        for(int start=0;start<choices.length;start+=across){
            LinearLayout filters=row();
            for(int i=start;i<start+across;i++){
                LinearLayout.LayoutParams p=across==2?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-2,-2);
                p.setMarginEnd(dp(4));filters.addView(choices[i],p);
            }
            LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2);
            fp.topMargin=dp(start==0?12:4);fp.bottomMargin=start+across==choices.length?dp(16):0;
            root.addView(filters,fp);
        }
        // A continuation can refer to a volume inside a different folder. Never select it as a visible row.
        BookProgressStore.Entry next=host.selecting()?null:host.continuation();
        if(next!=null){
            LinearLayout card=row();card.setPadding(dp(14),dp(14),dp(12),dp(14));card.setBackground(round(Ui.dark(context)?0xff292d32:0xffeae4d9,16));
            ImageView cover=cover(next.item,dp(75),dp(111));holder.cover=cover;holder.bound=next.item;card.addView(cover,new LinearLayout.LayoutParams(dp(75),dp(111)));
            LinearLayout copy=new LinearLayout(context);copy.setOrientation(LinearLayout.VERTICAL);copy.setPadding(dp(16),0,0,0);
            copy.addView(text("読書の続き",10,accent,true));
            TextView name=text(host.name(next.item),17,ink,true);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.topMargin=dp(5);copy.addView(name,np);
            if(!next.parentTitle.isEmpty()) {TextView series=text(next.parentTitle,11,muted,false);series.setSingleLine(true);series.setEllipsize(TextUtils.TruncateAt.END);copy.addView(series);}
            TextView progress=text(progressText(next),11,muted,false);copy.addView(progress);
            TextView resume=text("続きを読む  →",13,accent,true);resume.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            resume.setMinHeight(dp(48));copy.addView(resume,new LinearLayout.LayoutParams(-1,-2));
            card.setContentDescription("続きを読む: "+host.name(next.item));
            card.setFocusable(true);card.setOnClickListener(v->{if(!host.selecting())host.open(next.item);});
            card.addView(copy,new LinearLayout.LayoutParams(0,-2,1));root.addView(card,new LinearLayout.LayoutParams(-1,-2));
        }
        LinearLayout section=row();TextView caption=text(host.filter().equals("all")?"この本棚":host.filter().equals("reading")?"読書中の本":host.filter().equals("unread")?"未読の本":"読了した本",15,ink,true);
        section.setMinimumHeight(dp(52));section.addView(caption,new LinearLayout.LayoutParams(0,-2,1));caption.setGravity(Gravity.CENTER_VERTICAL);
        Button sort=button("並べ替え  ↓","本棚の並べ替え",host::sort);sort.setTextSize(12);sort.setTextColor(muted);sort.setMinWidth(dp(104));section.addView(sort,new LinearLayout.LayoutParams(-2,-2));root.addView(section);
    }
    private void card(Holder holder,FileItem item){
        LinearLayout root=holder.root;boolean collection=host.collection(item);String name=host.name(item);
        int pane=host.paneWidth();
        int width=Math.max(dp(78),(pane-dp(32))/Math.max(2,host.columns())-dp(16));int height=Math.round(width*1.44f);
        FrameLayout art=new FrameLayout(context);art.setPadding(0,0,collection?dp(7):0,collection?dp(7):0);
        if(collection){
            View back=new View(context);back.setBackground(round(Ui.dark(context)?0xff45484b:0xffd7cebf,5));FrameLayout.LayoutParams b=new FrameLayout.LayoutParams(-1,-1);b.leftMargin=dp(7);b.topMargin=dp(7);art.addView(back,b);
            View middle=new View(context);middle.setBackground(round(Ui.dark(context)?0xff60605d:0xffe7dece,5));FrameLayout.LayoutParams m=new FrameLayout.LayoutParams(-1,-1);m.leftMargin=dp(3);m.topMargin=dp(3);m.rightMargin=dp(3);m.bottomMargin=dp(3);art.addView(middle,m);
        }
        ImageView cover=cover(item,width,height);holder.cover=cover;holder.bound=item;FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-1);cp.rightMargin=collection?dp(7):0;cp.bottomMargin=collection?dp(7):0;art.addView(cover,cp);
        if(host.selected(item)){GradientDrawable outline=round(Color.TRANSPARENT,5);outline.setStroke(dp(3),accent);art.setForeground(outline);}
        Button menu=button("⋮","本の操作: "+name,()->host.actions(item));menu.setTextColor(0xff44413b);menu.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,20);
        menu.setBackground(new android.graphics.drawable.InsetDrawable(round(0xeef6f3ed,24),dp(8)));
        menu.setElevation(dp(6));
        FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.END);
        if(!host.selecting())art.addView(menu,mp);
        root.addView(art,new LinearLayout.LayoutParams(-1,height));
        LinearLayout line=row();TextView title=text(name,13,ink,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);title.setGravity(Gravity.TOP);title.setIncludeFontPadding(false);
        title.setMinLines(2);line.setMinimumHeight(dp(54));
        LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(0,-2,1);tp.topMargin=dp(9);line.addView(title,tp);
        root.addView(line,new LinearLayout.LayoutParams(-1,-2));
        TextView detail=text(host.detail(item),10,muted,false);detail.setSingleLine(true);detail.setEllipsize(TextUtils.TruncateAt.END);root.addView(detail);
        BookProgressStore.Entry progress=host.progress(item);
        if(progress!=null&&progress.opened){
            ProgressBar bar=new ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgress(progress.percent());bar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.dark(context)?0xff3b3d3d:0xffded8ce));
            LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(3));bp.topMargin=dp(8);bp.bottomMargin=dp(6);root.addView(bar,bp);
        }else{Space spacer=new Space(context);root.addView(spacer,new LinearLayout.LayoutParams(-1,dp(12)));}
        TextView status=text(host.status(item),10,progress!=null&&progress.reading()?accent:muted,false);root.addView(status);
        root.setOnClickListener(v->host.open(item));root.setOnLongClickListener(v->{host.select(item);return true;});root.setFocusable(true);
        root.setSelected(host.selected(item));
        root.setContentDescription((host.selecting()?"":collection?"シリーズを開く: ":"読む: ")+name+"、"+host.status(item));
    }
    private ImageView cover(FileItem item,int width,int height){
        ImageView image=new ImageView(context);image.setTag(item.path);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setImageDrawable(new BookCoverDrawable(host.name(item),host.collection(item)));image.setBackground(round(Ui.dark(context)?0xff272b2f:0xffe8e1d5,5));image.setClipToOutline(true);image.setElevation(dp(3));image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.cover(item,image);return image;
    }
    private void empty(LinearLayout root,FileItem item){
        root.setPadding(dp(24),dp(28),dp(24),dp(28));root.setGravity(Gravity.CENTER);
        String label=item.path.startsWith("action://loading")?"本棚を読み込んでいます":item.path.startsWith("action://empty-folder")?"まだ本がありません":item.path.startsWith("action://clear-filters")?"条件に合う本がありません":item.name;
        TextView title=text(label,16,ink,true);title.setGravity(Gravity.CENTER);root.addView(title);
        TextView help=text(item.path.startsWith("action://empty")?"本やシリーズのあるフォルダーを開いてください":"",12,muted,false);help.setGravity(Gravity.CENTER);root.addView(help);
        if(!item.path.startsWith("action://loading")){Button action=button(item.path.startsWith("action://clear-filters")?"すべての本を表示":item.name,item.name,()->host.open(item));root.addView(action,new LinearLayout.LayoutParams(-1,-2));}
    }
    private String progressText(BookProgressStore.Entry e){return e.total>0?(e.page+1)+" / "+e.total+(e.item.name.toLowerCase(Locale.ROOT).endsWith(".epub")?"章":"ページ")+" · "+e.percent()+"%":"読書位置を保存済み";}
    private LinearLayout row(){LinearLayout row=new LinearLayout(context);row.setOrientation(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);return row;}
    private TextView text(String value,int size,int color,boolean bold){TextView t=new TextView(context);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return t;}
    private Button button(String value,String description,Runnable action){Button b=new Button(context);b.setText(value);b.setTextSize(13);b.setTextColor(ink);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(4),0,dp(4),0);b.setBackgroundColor(Color.TRANSPARENT);b.setStateListAnimator(null);b.setContentDescription(description);b.setOnClickListener(v->action.run());return b;}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private int dp(float value){return Math.round(value*context.getResources().getDisplayMetrics().density);}
    @Override public void onViewRecycled(Holder holder){if(holder.cover!=null)host.cancel(holder.cover);super.onViewRecycled(holder);}
    @Override public void onViewDetachedFromWindow(Holder holder){if(holder.cover!=null)host.cancel(holder.cover);super.onViewDetachedFromWindow(holder);}
    @Override public void onViewAttachedToWindow(Holder holder){super.onViewAttachedToWindow(holder);if(holder.cover!=null&&holder.bound!=null&&holder.cover.getDrawable() instanceof BookCoverDrawable)host.cover(holder.bound,holder.cover);}
}
