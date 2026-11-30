package dev.orbital.strike;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import java.util.UUID;

/** A sustained, speed-limited orbital beam. All world mutations run on the server thread. */
final class Attack {
    private final OrbitalStrikePlugin plugin;
    final UUID targetId;
    final String targetName;
    private int remainingTicks, age;
    private final int warning;
    private World world;
    private double x,z;
    private ItemDisplay beam;
    private BlockDisplay fallback;
    private boolean firing;
    private double lastCutX=Double.NaN,lastCutZ=Double.NaN;
    int strikesFired;
    String endReason="duration elapsed";
    Attack(OrbitalStrikePlugin plugin, Player target, int seconds, int cycles) {
        this.plugin=plugin; targetId=target.getUniqueId(); targetName=target.getName();
        warning=Math.max(0,Math.min(100,plugin.getConfig().getInt("laser.warning-ticks",40)));
        remainingTicks=warning+(cycles==1?100:seconds*20);
    }
    int remainingSeconds(){return Math.max(0,(remainingTicks+19)/20);}
    void extend(int seconds,int max){remainingTicks=Math.min(remainingTicks+seconds*20,max*20+warning);}
    void reset(int seconds){remainingTicks=seconds*20+(firing?0:warning);}
    void begin(){Player p=Bukkit.getPlayer(targetId); if(p!=null){Fx.title(p,"&cORBITAL LASER","&eTarget acquired",0,35,10); sound(p,"charge",Sound.BLOCK_BEACON_POWER_SELECT,1f);}}
    void finished(){clearVisual(); Player p=Bukkit.getPlayer(targetId); if(p!=null){p.stopSound("orbital:beam",SoundCategory.MASTER); if(firing) sound(p,"shutdown",Sound.BLOCK_BEACON_DEACTIVATE,0.8f);}}
    private void clearVisual(){if(beam!=null){beam.remove();beam=null;} if(fallback!=null){fallback.remove();fallback=null;}}
    private boolean custom(){return plugin.getConfig().getBoolean("laser.custom-resource-pack",true);}
    private void sound(Player p,String key,Sound vanilla,float volume){if(!plugin.settings().sounds)return; if(custom())p.playSound(p.getLocation(),"orbital:"+key,SoundCategory.MASTER,volume,1f);else p.playSound(p.getLocation(),vanilla,SoundCategory.MASTER,volume,0.8f);}
    private void render(double y,double height,float width){
        Location at=new Location(world,x,y,z);
        if(custom()){
            if(fallback!=null){fallback.remove();fallback=null;}
            if(beam==null||!beam.isValid()){
                beam=world.spawn(at,ItemDisplay.class,d->{ItemStack stack=new ItemStack(Material.PAPER);ItemMeta meta=stack.getItemMeta();meta.setCustomModelData(82001);stack.setItemMeta(meta);d.setItemStack(stack);d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);d.setBrightness(new Display.Brightness(15,15));d.setViewRange(4f);d.setDisplayWidth(8f);d.setDisplayHeight(320f);d.setPersistent(false);d.setShadowRadius(0);d.setShadowStrength(0);});
            }
            beam.teleport(at); beam.setTransformation(new Transformation(new Vector3f(0,(float)height/2,0),new Quaternionf(),new Vector3f(width,(float)height,width),new Quaternionf()));
        } else {
            if(beam!=null){beam.remove();beam=null;}
            if(fallback==null||!fallback.isValid())fallback=world.spawn(at,BlockDisplay.class,d->{d.setBlock(Material.YELLOW_STAINED_GLASS.createBlockData());d.setBrightness(new Display.Brightness(15,15));d.setPersistent(false);d.setViewRange(4f);d.setDisplayWidth(8f);d.setDisplayHeight(320f);});
            fallback.teleport(at);fallback.setTransformation(new Transformation(new Vector3f(-width/2,0,-width/2),new Quaternionf(),new Vector3f(width,(float)height,width),new Quaternionf()));
        }
    }
    boolean tick(){
        Player p=Bukkit.getPlayer(targetId); if(p==null||--remainingTicks<=0){endReason="target unavailable or duration elapsed";return true;}
        Settings s=plugin.settings(); if(p.isDead()){clearVisual();return s.stopOnTargetDeath;} Location l=p.getLocation();
        if(world!=p.getWorld()){clearVisual();world=p.getWorld();x=l.getX();z=l.getZ();lastCutX=Double.NaN;}
        if(s.disabledWorlds.contains(world.getName().toLowerCase(java.util.Locale.ROOT)))return true;
        double dx=l.getX()-x,dz=l.getZ()-z,dist=Math.hypot(dx,dz);
        double speed=Math.max(.05,Math.min(1.5,plugin.getConfig().getDouble("laser.tracking-blocks-per-tick",.24)));
        if(dist>0){double k=Math.min(1,speed/dist);x+=dx*k;z+=dz*k;}
        if(!world.isChunkLoaded(((int)Math.floor(x))>>4,((int)Math.floor(z))>>4)){clearVisual();return false;}
        int ground=resolveImpactY(world,x,l.getY(),z);double y=ground+1.0;
        double height=Math.max(2,Math.min(s.beamHeight,world.getMaxHeight()+16-y));
        age++;
        if(age<=warning){if(age%3==0){Fx.ring(world,x,y+.15,z,2,24,Fx.dust(Fx.RED,1.3f));Fx.beam(world,x,z,y,y+height,.1,Fx.RED,1f,false,1); }return false;}
        if(!firing){firing=true;sound(p,"ignite",Sound.ENTITY_WARDEN_SONIC_BOOM,1f);Fx.title(p,"&6LASER ACTIVE","&eKEEP MOVING",0,25,10);}
        if((age-warning-1)%80==0)sound(p,"beam",Sound.BLOCK_BEACON_AMBIENT,0.75f);
        float width=(float)Math.max(.25,Math.min(6,plugin.getConfig().getDouble("laser.width",2.2)));
        render(y,height,width*(float)(1+.04*Math.sin(age*.7)));
        if(age%2==0){Fx.p(world,Particle.FLAME,x,y+.6,z,12,width*.6,.45,width*.6,.08,null);Fx.p(world,Particle.SMOKE_LARGE,x,y+1,z,8,width*.7,.8,width*.7,.04,null);Fx.p(world,Particle.FIREWORKS_SPARK,x,y+.4,z,10,.7,.3,.7,.18,null);}
        if(age%10==0){
            if(s.damageEnabled)for(Entity e:world.getNearbyEntities(new Location(world,x,y+1,z),s.damageRadius,4,s.damageRadius)){
                if(!(e instanceof LivingEntity le)||e instanceof ArmorStand)continue;
                if(e instanceof Player?!s.damagePlayers:!s.damageMobs)continue;
                if(Math.hypot(e.getLocation().getX()-x,e.getLocation().getZ()-z)>s.damageRadius)continue;
                le.damage(Math.max(0,plugin.getConfig().getDouble("laser.damage-per-pulse",8)));if(s.igniteTicks>0)le.setFireTicks(s.igniteTicks);
            }
            if(plugin.getConfig().getBoolean("laser.terrain-destruction",true)&&plugin.destruction().pendingBlocks()<s.maxBlocksPerSecond*2&&(Double.isNaN(lastCutX)||Math.hypot(x-lastCutX,z-lastCutZ)>1.4||age%40==0)){
                plugin.destruction().submit(CraterBuilder.build(plugin,world,x,ground,z,Math.max(1,Math.min(7,s.craterRadius))));lastCutX=x;lastCutZ=z;strikesFired++;
            }
        }
        if(age%20==0)Fx.actionbar(p,"&cORBITAL LASER &7| &f"+remainingSeconds()+"s");
        return false;
    }
    static int resolveImpactY(World w,double x,double y,double z){int bx=(int)Math.floor(x),bz=(int)Math.floor(z);int start=Math.min(w.getMaxHeight()-1,(int)Math.floor(y)+2);int stop=Math.max(w.getMinHeight(),start-48);for(int yy=start;yy>=stop;yy--){Block b=w.getBlockAt(bx,yy,bz);if(b.isLiquid()||!b.isPassable())return yy;}return Math.max(w.getMinHeight(),stop);}
}
