package local.filehub.android;

import java.util.*;

/** Looks only far enough into a visible collection to find one cover, never catalogs its whole tree. */
final class BookCoverResolver {
    interface Source { List<FileItem> list(FileItem folder) throws Exception; }
    private static final class Node {final FileItem folder;final int depth;Node(FileItem f,int d){folder=f;depth=d;}}
    static FileItem resolve(FileItem root,Source source)throws Exception{
        if(!root.directory)return root;
        ArrayDeque<Node> pending=new ArrayDeque<>();pending.add(new Node(root,0));Set<String> visited=new HashSet<>();int queries=0;
        while(!pending.isEmpty()&&queries<6){
            ReadScope.checkCurrent();Node node=pending.removeFirst();if(!visited.add(node.folder.path))continue;
            List<FileItem> entries=new ArrayList<>(source.list(node.folder));queries++;
            entries.removeIf(item->item.name.startsWith(".")||item.name.startsWith("__MACOSX"));
            entries.sort((a,b)->NaturalNameOrder.compare(a.name,b.name));
            FileItem first=null;
            for(FileItem item:entries){
                if(item.directory||!image(item.name))continue;
                if(first==null)first=item;
                if(item.name.toLowerCase(Locale.ROOT).matches("(?:.*[ _-])?(?:cover|front|folder|表紙)(?:[ _.-].*)?"))return item;
            }
            if(first!=null)return first;
            for(FileItem item:entries)if(!item.directory&&book(item.name))return item;
            if(node.depth<3){int added=0;for(FileItem item:entries)if(item.directory&&added++<3)pending.addLast(new Node(item,node.depth+1));}
        }
        return null;
    }
    static boolean image(String name){return name.toLowerCase(Locale.ROOT).matches(".*\\.(?:jpe?g|png|webp|gif|avif|bmp)$");}
    static boolean book(String name){return name.toLowerCase(Locale.ROOT).matches(".*\\.(?:pdf|epub|cbz)$");}
}
